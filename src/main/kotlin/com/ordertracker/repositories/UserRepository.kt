package com.ordertracker.repositories

import com.ordertracker.models.AppUser
import com.ordertracker.models.UserRole
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import java.util.Optional
import java.util.UUID

@Repository
interface UserRepository : JpaRepository<AppUser, UUID> {
    @EntityGraph(attributePaths = ["organization"])
    fun findByUsername(username: String): Optional<AppUser>

    fun existsByUsername(username: String): Boolean

    fun findByOrganizationIdOrderByFullNameAsc(orgId: UUID): List<AppUser>

    fun countByOrganizationId(orgId: UUID): Long

    fun countByOrganizationIdAndRoleAndActiveTrue(orgId: UUID, role: UserRole): Long

    fun countByRoleNot(role: UserRole): Long

    @Modifying
    @Query("delete from AppUser u where u.organization.id = :orgId")
    fun deleteByOrganizationId(orgId: UUID)
}
