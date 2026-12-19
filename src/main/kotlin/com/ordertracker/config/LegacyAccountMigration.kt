package com.ordertracker.config

import org.slf4j.LoggerFactory
import org.springframework.boot.CommandLineRunner
import org.springframework.core.annotation.Order
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Timestamp
import java.time.LocalDateTime
import java.util.UUID

/**
 * Databases from before employee accounts existed kept each login on the `organizations` row
 * (columns username / password_hash / role). This moves every such login into `app_users`:
 * a company login becomes that company's ORG_ADMIN, the old super admin row becomes the
 * SUPER_ADMIN user. Same usernames and passwords, so nobody has to do anything.
 *
 * Safe to run on every start: it does nothing once those columns are empty or absent.
 */
@Component
@Order(1)
class LegacyAccountMigration(
    private val jdbc: JdbcTemplate,
    private val tx: TransactionTemplate
) : CommandLineRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(vararg args: String) {
        if (!hasLegacyColumns()) return

        // The old columns were NOT NULL; new companies don't fill them.
        for (col in listOf("username", "password_hash", "role")) {
            runCatching { jdbc.execute("ALTER TABLE organizations ALTER COLUMN $col DROP NOT NULL") }
                .onFailure { log.debug("Could not relax NOT NULL on organizations.{}: {}", col, it.message) }
        }

        tx.executeWithoutResult {
            val rows = jdbc.queryForList(
                "SELECT id, username, password_hash, name, role, created_at FROM organizations WHERE username IS NOT NULL"
            )
            for (row in rows) {
                val orgId = row["id"]
                val username = row["username"] as String
                val isSuperAdmin = row["role"]?.toString() == "SUPER_ADMIN"
                val taken = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE username = ?", Long::class.java, username)!! > 0
                if (!taken) {
                    jdbc.update(
                        "INSERT INTO app_users (id, username, password_hash, full_name, role, org_id, active, created_at) " +
                            "VALUES (?, ?, ?, ?, ?, ?, TRUE, ?)",
                        UUID.randomUUID(), username, row["password_hash"], row["name"],
                        if (isSuperAdmin) "SUPER_ADMIN" else "ORG_ADMIN",
                        if (isSuperAdmin) null else orgId,
                        row["created_at"] ?: Timestamp.valueOf(LocalDateTime.now())
                    )
                }
                if (isSuperAdmin) {
                    jdbc.update("DELETE FROM organizations WHERE id = ?", orgId)
                } else {
                    jdbc.update("UPDATE organizations SET username = NULL, password_hash = NULL, role = NULL WHERE id = ?", orgId)
                }
                log.info("Migrated login '{}' to an employee account ({})", username, if (isSuperAdmin) "super admin" else "company admin")
            }
        }
    }

    private fun hasLegacyColumns(): Boolean = runCatching {
        jdbc.queryForList("SELECT username, password_hash, role FROM organizations WHERE 1 = 0")
        true
    }.getOrDefault(false)
}
