package com.ordertracker.config

import com.ordertracker.models.AppUser
import com.ordertracker.models.UserRole
import com.ordertracker.repositories.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.security.crypto.password.PasswordEncoder

@Configuration
class DataInitializer {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Runs after [LegacyAccountMigration], so an old super admin row is migrated rather than duplicated. */
    @Bean
    @Order(2)
    fun initSuperAdmin(
        userRepository: UserRepository,
        passwordEncoder: PasswordEncoder,
        @Value("\${app.admin.username}") adminUsername: String,
        @Value("\${app.admin.password}") adminPassword: String
    ): CommandLineRunner = CommandLineRunner {
        if (!userRepository.existsByUsername(adminUsername)) {
            userRepository.save(
                AppUser(
                    username = adminUsername,
                    passwordHash = passwordEncoder.encode(adminPassword),
                    fullName = "Super Admin",
                    role = UserRole.SUPER_ADMIN
                )
            )
            log.warn("Super admin '{}' created. Sign in and change its password from the account menu.", adminUsername)
        }
    }
}
