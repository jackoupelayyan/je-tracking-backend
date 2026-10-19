package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional
class OrderService(
    private val orderRepository: OrderRepository,
    private val orderUpdateRepository: OrderUpdateRepository,
    private val orgRepository: OrganizationRepository
) {
    fun createOrder(orgUsername: String, request: CreateOrderRequest): OrderResponse {
        val org = orgRepository.findByUsername(orgUsername)
            .orElseThrow { IllegalArgumentException("Organization not found") }

        val trackingNumber = generateUniqueTrackingNumber()
        val order = Order(
            trackingNumber = trackingNumber,
            organization = org,
            customerName = request.customerName,
            customerPhone = request.customerPhone,
            origin = request.origin,
            destination = request.destination,
            description = request.description
        )
        val saved = orderRepository.save(order)
        return saved.toResponse()
    }

    fun getOrdersByOrg(orgUsername: String): List<OrderResponse> {
        val org = orgRepository.findByUsername(orgUsername)
            .orElseThrow { IllegalArgumentException("Organization not found") }
        return orderRepository.findByOrganizationId(org.id).map { it.toResponse() }
    }

    fun getOrderByTracking(trackingNumber: String): OrderResponse {
        val order = orderRepository.findByTrackingNumber(trackingNumber)
            .orElseThrow { NoSuchElementException("Order not found for tracking: $trackingNumber") }
        return order.toResponse()
    }

    fun getAllOrders(): List<OrderResponse> =
        orderRepository.findAll().map { it.toResponse() }

    fun addUpdate(orderId: UUID, orgUsername: String, request: OrderUpdateRequest): OrderUpdateResponse {
        val order = orderRepository.findById(orderId)
            .orElseThrow { NoSuchElementException("Order not found") }
        if (order.organization.username != orgUsername) {
            throw IllegalAccessException("Not authorized to update this order")
        }
        val update = OrderUpdate(order = order, message = request.message, location = request.location)
        val saved = orderUpdateRepository.save(update)
        return saved.toResponse()
    }

    fun updateStatus(orderId: UUID, orgUsername: String, request: UpdateStatusRequest): OrderResponse {
        val order = orderRepository.findById(orderId)
            .orElseThrow { NoSuchElementException("Order not found") }
        if (order.organization.username != orgUsername) {
            throw IllegalAccessException("Not authorized to update this order")
        }
        order.status = request.status
        return orderRepository.save(order).toResponse()
    }

    private fun generateUniqueTrackingNumber(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        var tracking: String
        do {
            tracking = "TRK-" + (1..6).map { chars.random() }.joinToString("")
        } while (orderRepository.existsByTrackingNumber(tracking))
        return tracking
    }

    private fun Order.toResponse() = OrderResponse(
        id = id,
        trackingNumber = trackingNumber,
        organizationName = organization.name,
        customerName = customerName,
        customerPhone = customerPhone,
        origin = origin,
        destination = destination,
        description = description,
        status = status,
        createdAt = createdAt,
        updates = orderUpdateRepository.findByOrderIdOrderByCreatedAtAsc(id).map { it.toResponse() }
    )

    private fun OrderUpdate.toResponse() = OrderUpdateResponse(id, message, location, createdAt)
}
