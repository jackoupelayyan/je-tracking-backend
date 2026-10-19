package com.ordertracker.repositories

import com.ordertracker.models.Order
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.Optional
import java.util.UUID

@Repository
interface OrderRepository : JpaRepository<Order, UUID> {
    fun findByTrackingNumber(trackingNumber: String): Optional<Order>
    fun findByOrganizationId(orgId: UUID): List<Order>
    fun existsByTrackingNumber(trackingNumber: String): Boolean
}
