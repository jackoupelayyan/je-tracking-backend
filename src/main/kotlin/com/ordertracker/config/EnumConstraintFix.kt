package com.ordertracker.config

import com.ordertracker.models.*
import org.slf4j.LoggerFactory
import org.springframework.boot.CommandLineRunner
import org.springframework.core.annotation.Order
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component

/**
 * Hibernate adds a CHECK constraint listing the allowed values to every enum column when it creates
 * a table (e.g. `type in ('GENERAL','TEAM','DIRECT')`), but `ddl-auto: update` never updates it.
 * So when an update adds a value (a new chat channel type, a new role…), databases created by an older
 * version reject it. This drops any such constraint that doesn't list every current value; the app
 * validates these values itself. Runs first on every start and does nothing when all is in order.
 * Works on PostgreSQL and H2 (both have information_schema.check_constraints).
 */
@Component
@Order(0)
class EnumConstraintFix(private val jdbc: JdbcTemplate) : CommandLineRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    private val enumColumns: List<Triple<String, String, List<String>>> = listOf(
        Triple("chat_channels", "type", ChannelType.entries.map { it.name }),
        Triple("notifications", "type", NotificationType.entries.map { it.name }),
        Triple("app_users", "role", UserRole.entries.map { it.name }),
        Triple("orders", "status", OrderStatus.entries.map { it.name }),
        Triple("order_updates", "status", OrderStatus.entries.map { it.name }),
        Triple("org_disabled_features", "feature", Feature.entries.map { it.name }),
    )

    override fun run(vararg args: String) {
        for ((table, column, values) in enumColumns) {
            val constraints = runCatching {
                jdbc.queryForList(
                    "SELECT tc.constraint_name AS name, cc.check_clause AS clause " +
                        "FROM information_schema.table_constraints tc " +
                        "JOIN information_schema.check_constraints cc " +
                        "ON cc.constraint_name = tc.constraint_name AND cc.constraint_schema = tc.constraint_schema " +
                        "WHERE tc.constraint_type = 'CHECK' AND lower(tc.table_name) = ?",
                    table
                )
            }.onFailure { log.debug("Could not read constraints of {}: {}", table, it.message) }.getOrNull() ?: continue
            for (row in constraints) {
                val name = row["name"]?.toString() ?: continue
                val clause = row["clause"]?.toString() ?: continue
                val listsValues = clause.contains(column, ignoreCase = true) && values.any { clause.contains("'$it'") }
                val outdated = values.any { !clause.contains("'$it'") }
                if (listsValues && outdated) {
                    runCatching { jdbc.execute("ALTER TABLE $table DROP CONSTRAINT \"$name\"") }
                        .onSuccess { log.info("Dropped outdated value check {} on {}.{}", name, table, column) }
                        .onFailure { log.warn("Could not drop check {} on {}: {}", name, table, it.message) }
                }
            }
        }
    }
}
