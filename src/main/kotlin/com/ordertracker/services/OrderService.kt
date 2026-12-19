package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.BadRequestException
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.time.LocalDateTime
import java.util.UUID

@Service
@Transactional
class OrderService(
    private val orderRepository: OrderRepository,
    private val orgRepository: OrganizationRepository
) {
    private val random = SecureRandom()

    fun createOrder(orgUsername: String, request: CreateOrderRequest): OrderResponse {
        val org = findOrgByUsername(orgUsername)
        val order = Order(
            trackingNumber = generateUniqueTrackingNumber(),
            organization = org,
            customerName = request.customerName.trim(),
            customerPhone = request.customerPhone.clean(),
            customerEmail = request.customerEmail.clean(),
            origin = request.origin.trim(),
            destination = request.destination.trim(),
            description = request.description.clean(),
            estimatedDelivery = request.estimatedDelivery
        )
        order.updates.add(
            OrderUpdate(order = order, message = "Order created", location = order.origin, status = OrderStatus.PENDING)
        )
        return orderRepository.save(order).toResponse()
    }

    @Transactional(readOnly = true)
    fun getOrdersByOrg(orgUsername: String, status: OrderStatus?, query: String?): List<OrderResponse> {
        val org = findOrgByUsername(orgUsername)
        return orderRepository.findByOrganizationIdOrderByCreatedAtDesc(org.id!!)
            .filter(status, query)
            .map { it.toResponse() }
    }

    @Transactional(readOnly = true)
    fun getOrderForOrg(orderId: UUID, orgUsername: String): OrderResponse =
        findOwnedOrder(orderId, orgUsername).toResponse()

    @Transactional(readOnly = true)
    fun getPublicOrder(trackingNumber: String): PublicOrderResponse {
        val order = orderRepository.findByTrackingNumber(trackingNumber.trim().uppercase())
            .orElseThrow { NotFoundException("No order found with tracking number $trackingNumber") }
        return order.toPublicResponse()
    }

    @Transactional(readOnly = true)
    fun getAllOrders(status: OrderStatus?, query: String?): List<OrderResponse> =
        orderRepository.findAllByOrderByCreatedAtDesc().filter(status, query).map { it.toResponse() }

    fun updateOrder(orderId: UUID, orgUsername: String, request: UpdateOrderRequest): OrderResponse {
        val order = findOwnedOrder(orderId, orgUsername)
        order.customerName = request.customerName.trim()
        order.customerPhone = request.customerPhone.clean()
        order.customerEmail = request.customerEmail.clean()
        order.origin = request.origin.trim()
        order.destination = request.destination.trim()
        order.description = request.description.clean()
        order.estimatedDelivery = request.estimatedDelivery
        order.touch()
        return order.toResponse()
    }

    fun deleteOrder(orderId: UUID, orgUsername: String) {
        orderRepository.delete(findOwnedOrder(orderId, orgUsername))
    }

    fun addUpdate(orderId: UUID, orgUsername: String, request: OrderUpdateRequest): OrderResponse {
        val order = findOwnedOrder(orderId, orgUsername)
        request.status?.let { order.status = it }
        order.updates.add(
            OrderUpdate(
                order = order,
                message = request.message.trim(),
                location = request.location.clean(),
                status = order.status
            )
        )
        order.touch()
        return orderRepository.saveAndFlush(order).toResponse()
    }

    fun updateStatus(orderId: UUID, orgUsername: String, request: UpdateStatusRequest): OrderResponse {
        val order = findOwnedOrder(orderId, orgUsername)
        if (order.status == request.status && request.message.isNullOrBlank()) {
            throw BadRequestException("Order is already ${request.status.label}")
        }
        order.status = request.status
        // Every status change is recorded on the public timeline.
        order.updates.add(
            OrderUpdate(
                order = order,
                message = request.message.clean() ?: "Status changed to ${request.status.label}",
                location = request.location.clean(),
                status = request.status
            )
        )
        order.touch()
        return orderRepository.saveAndFlush(order).toResponse()
    }

    @Transactional(readOnly = true)
    fun orgStats(orgUsername: String): OrgStatsResponse {
        val org = findOrgByUsername(orgUsername)
        val byStatus = fillStatuses(orderRepository.countByStatusForOrg(org.id!!))
        val weekAgo = LocalDateTime.now().minusDays(7)
        return OrgStatsResponse(
            total = byStatus.values.sum(),
            byStatus = byStatus,
            createdLast7Days = orderRepository.countByOrganizationIdAndCreatedAtAfter(org.id, weekAgo),
            deliveredLast7Days = orderRepository.countDeliveredSince(org.id, weekAgo)
        )
    }

    @Transactional(readOnly = true)
    fun adminStats(): AdminStatsResponse {
        val byStatus = fillStatuses(orderRepository.countByStatus())
        return AdminStatsResponse(
            totalOrganizations = orgRepository.countByRole(UserRole.ORG),
            totalOrders = byStatus.values.sum(),
            byStatus = byStatus,
            createdLast7Days = orderRepository.countByCreatedAtAfter(LocalDateTime.now().minusDays(7))
        )
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun fillStatuses(counts: List<StatusCount>): Map<OrderStatus, Long> {
        val found = counts.associate { it.status to it.count }
        return OrderStatus.entries.associateWith { found[it] ?: 0L }
    }

    private fun findOrgByUsername(username: String): Organization =
        orgRepository.findByUsername(username).orElseThrow { NotFoundException("Organization not found") }

    /** Another org's order answers 404, not 403, so order ids can't be probed across orgs. */
    private fun findOwnedOrder(orderId: UUID, orgUsername: String): Order =
        orderRepository.findWithDetailsById(orderId)
            .filter { it.organization.username == orgUsername }
            .orElseThrow { NotFoundException("Order not found") }

    private fun List<Order>.filter(status: OrderStatus?, query: String?): List<Order> {
        val q = query?.trim()?.lowercase()?.ifBlank { null }
        return filter { o ->
            (status == null || o.status == status) &&
                (q == null || listOfNotNull(
                    o.trackingNumber, o.customerName, o.customerPhone, o.customerEmail,
                    o.origin, o.destination, o.organization.name
                ).any { it.lowercase().contains(q) })
        }
    }

    private fun String?.clean(): String? = this?.trim()?.ifBlank { null }

    private fun generateUniqueTrackingNumber(): String {
        // No 0/O/1/I so codes are easy to read out over the phone.
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        var tracking: String
        do {
            tracking = "TRK-" + (1..8).map { chars[random.nextInt(chars.length)] }.joinToString("")
        } while (orderRepository.existsByTrackingNumber(tracking))
        return tracking
    }

    private fun OrderUpdate.toResponse() = OrderUpdateResponse(id!!, message, location, status, createdAt)

    private fun Order.toResponse() = OrderResponse(
        id = id!!,
        trackingNumber = trackingNumber,
        organizationName = organization.name,
        customerName = customerName,
        customerPhone = customerPhone,
        customerEmail = customerEmail,
        origin = origin,
        destination = destination,
        description = description,
        estimatedDelivery = estimatedDelivery,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt ?: createdAt,
        updates = updates.sortedBy { it.createdAt }.map { it.toResponse() }
    )

    private fun Order.toPublicResponse() = PublicOrderResponse(
        trackingNumber = trackingNumber,
        organizationName = organization.name,
        customerName = maskName(customerName),
        origin = origin,
        destination = destination,
        description = description,
        estimatedDelivery = estimatedDelivery,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt ?: createdAt,
        updates = updates.sortedBy { it.createdAt }.map { it.toResponse() }
    )

    /** "John Michael Doe" -> "John D." */
    private fun maskName(name: String): String {
        val parts = name.trim().split(Regex("\\s+"))
        return if (parts.size < 2) parts.first() else "${parts.first()} ${parts.last().first().uppercaseChar()}."
    }
}
