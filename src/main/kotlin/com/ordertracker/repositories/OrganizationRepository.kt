package com.ordertracker.repositories

import com.ordertracker.models.Organization
import com.ordertracker.models.UserRole
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.Optional
import java.util.UUID

@Repository
interface OrganizationRepository : JpaRepository<Organization, UUID> {
    fun findByUsername(username: String): Optional<Organization>
    fun existsByUsername(username: String): Boolean
    fun findByRoleOrderByCreatedAtDesc(role: UserRole): List<Organization>
    fun countByRole(role: UserRole): Long
}
