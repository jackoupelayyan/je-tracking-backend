package com.ordertracker.repositories

import com.ordertracker.models.Team
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface TeamRepository : JpaRepository<Team, UUID> {
    @EntityGraph(attributePaths = ["members"])
    fun findByOrganizationIdOrderByNameAsc(orgId: UUID): List<Team>

    fun existsByOrganizationIdAndNameIgnoreCase(orgId: UUID, name: String): Boolean
}
