package com.ordertracker.config

import com.ordertracker.models.Organization
import com.ordertracker.models.UserRole
import com.ordertracker.repositories.OrganizationRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.crypto.password.PasswordEncoder

@Configuration
class DataInitializer {
    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun initSuperAdmin(
        orgRepository: OrganizationRepository,
        passwordEncoder: PasswordEncoder,
        @Value("\${app.admin.username}") adminUsername: String,
        @Value("\${app.admin.password}") adminPassword: String
    ): CommandLineRunner = CommandLineRunner {
        if (!orgRepository.existsByUsername(adminUsername)) {
            orgRepository.save(
                Organization(
                    username = adminUsername,
                    passwordHash = passwordEncoder.encode(adminPassword),
                    name = "Super Admin",
                    role = UserRole.SUPER_ADMIN
                )
            )
            log.warn("Super admin '{}' created. Sign in and change its password from the admin panel.", adminUsername)
        }
    }
}
