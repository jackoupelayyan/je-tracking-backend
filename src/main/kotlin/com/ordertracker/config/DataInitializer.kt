package com.ordertracker.config

import com.ordertracker.models.Organization
import com.ordertracker.models.UserRole
import com.ordertracker.repositories.OrganizationRepository
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.crypto.password.PasswordEncoder

@Configuration
class DataInitializer {

    @Bean
    fun initSuperAdmin(
        orgRepository: OrganizationRepository,
        passwordEncoder: PasswordEncoder
    ): CommandLineRunner = CommandLineRunner {
        // Create super admin on first run if not exists
        if (!orgRepository.existsByUsername("superadmin")) {
            val superAdmin = Organization(
                username = "superadmin",
                passwordHash = passwordEncoder.encode("admin123"),  // Change this!
                name = "Super Admin",
                role = UserRole.SUPER_ADMIN
            )
            orgRepository.save(superAdmin)
            println("✅ Super admin created — username: superadmin / password: admin123 (CHANGE THIS!)")
        }
    }
}
