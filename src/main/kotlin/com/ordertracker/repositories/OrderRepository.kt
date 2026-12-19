package com.ordertracker.repositories

import com.ordertracker.models.Order
import com.ordertracker.models.OrderStatus
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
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
    @EntityGraph(attributePaths = ["organization", "updates"])
    fun findByTrackingNumber(trackingNumber: String): Optional<Order>

    @EntityGraph(attributePaths = ["organization", "updates"])
    fun findByOrganizationIdOrderByCreatedAtDesc(orgId: UUID): List<Order>

    @EntityGraph(attributePaths = ["organization", "updates"])
    fun findAllByOrderByCreatedAtDesc(): List<Order>

    @EntityGraph(attributePaths = ["organization", "updates"])
    fun findWithDetailsById(id: UUID): Optional<Order>

    fun existsByTrackingNumber(trackingNumber: String): Boolean

    fun countByOrganizationId(orgId: UUID): Long

    @Query("select count(o) from Order o where o.organization.id = :orgId and o.status not in (com.ordertracker.models.OrderStatus.DELIVERED, com.ordertracker.models.OrderStatus.CANCELLED)")
    fun countActiveByOrganizationId(orgId: UUID): Long

    @Query("select o.status as status, count(o) as count from Order o where o.organization.id = :orgId group by o.status")
    fun countByStatusForOrg(orgId: UUID): List<StatusCount>

    @Query("select o.status as status, count(o) as count from Order o group by o.status")
    fun countByStatus(): List<StatusCount>

    fun countByOrganizationIdAndCreatedAtAfter(orgId: UUID, after: LocalDateTime): Long

    fun countByCreatedAtAfter(after: LocalDateTime): Long

    @Query(
        "select count(o) from Order o where o.organization.id = :orgId " +
            "and o.status = com.ordertracker.models.OrderStatus.DELIVERED and o.updatedAt > :after"
    )
    fun countDeliveredSince(orgId: UUID, after: LocalDateTime): Long
}
