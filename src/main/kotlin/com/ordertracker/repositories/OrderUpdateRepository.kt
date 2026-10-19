package com.ordertracker.repositories

import com.ordertracker.models.OrderUpdate
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface OrderUpdateRepository : JpaRepository<OrderUpdate, UUID> {
    fun findByOrderIdOrderByCreatedAtAsc(orderId: UUID): List<OrderUpdate>
}
