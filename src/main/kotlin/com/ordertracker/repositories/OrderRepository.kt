package com.ordertracker.repositories

import com.ordertracker.models.Order
import com.ordertracker.models.OrderStatus
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

interface StatusCount {
    val status: OrderStatus
    val count: Long
}

@Repository
interface OrderRepository : JpaRepository<Order, UUID> {
    @EntityGraph(attributePaths = ["organization", "updates", "updates.author", "assignedTo", "createdBy", "team"])
    fun findByTrackingNumber(trackingNumber: String): Optional<Order>

    @EntityGraph(attributePaths = ["organization", "updates", "updates.author", "assignedTo", "createdBy", "team"])
    fun findByOrganizationIdOrderByCreatedAtDesc(orgId: UUID): List<Order>

    @EntityGraph(attributePaths = ["organization", "updates", "updates.author", "assignedTo", "createdBy", "team"])
    fun findAllByOrderByCreatedAtDesc(): List<Order>

    @EntityGraph(attributePaths = ["organization", "updates", "updates.author", "assignedTo", "createdBy", "team"])
    fun findWithDetailsById(id: UUID): Optional<Order>

    fun existsByTrackingNumber(trackingNumber: String): Boolean

    fun countByOrganizationId(orgId: UUID): Long

    @Query("select count(o) from Order o where o.organization.id = :orgId and o.status not in (com.ordertracker.models.OrderStatus.DELIVERED, com.ordertracker.models.OrderStatus.CANCELLED)")
    fun countActiveByOrganizationId(orgId: UUID): Long

    @Query("select o.status as status, count(o) as count from Order o group by o.status")
    fun countByStatus(): List<StatusCount>

    fun countByCreatedAtAfter(after: LocalDateTime): Long

    /** Plain list (no fetch graph) for bulk deletes. */
    fun findByOrganizationId(orgId: UUID): List<Order>

    @Modifying
    @Query("update Order o set o.assignedTo = null where o.assignedTo.id = :userId")
    fun clearAssignee(userId: UUID)

    @Modifying
    @Query("update Order o set o.createdBy = null where o.createdBy.id = :userId")
    fun clearCreatedBy(userId: UUID)

    @Modifying
    @Query("update Order o set o.team = null where o.team.id = :teamId")
    fun clearTeam(teamId: UUID)
}
