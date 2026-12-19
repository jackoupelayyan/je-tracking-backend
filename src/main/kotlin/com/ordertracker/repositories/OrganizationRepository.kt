package com.ordertracker.repositories

import com.ordertracker.models.Organization
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface OrganizationRepository : JpaRepository<Organization, UUID> {
    fun findAllByOrderByCreatedAtDesc(): List<Organization>
}
