package com.ordertracker.controllers

import com.ordertracker.dto.*
import com.ordertracker.models.OrderStatus
import com.ordertracker.services.OrderService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/org")
class OrgController(private val orderService: OrderService) {

    @GetMapping("/stats")
    fun stats(@AuthenticationPrincipal username: String): OrgStatsResponse = orderService.orgStats(username)

    @GetMapping("/orders")
    fun getMyOrders(
        @AuthenticationPrincipal username: String,
        @RequestParam(required = false) status: OrderStatus?,
        @RequestParam(required = false) q: String?
    ): List<OrderResponse> = orderService.getOrdersByOrg(username, status, q)

    @PostMapping("/orders")
    fun createOrder(
        @AuthenticationPrincipal username: String,
        @Valid @RequestBody request: CreateOrderRequest
    ): ResponseEntity<OrderResponse> =
        ResponseEntity.status(201).body(orderService.createOrder(username, request))

    @GetMapping("/orders/{id}")
    fun getOrder(@AuthenticationPrincipal username: String, @PathVariable id: UUID): OrderResponse =
        orderService.getOrderForOrg(id, username)

    @PutMapping("/orders/{id}")
    fun updateOrder(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateOrderRequest
    ): OrderResponse = orderService.updateOrder(id, username, request)

    @DeleteMapping("/orders/{id}")
    fun deleteOrder(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        orderService.deleteOrder(id, username)
        return ResponseEntity.noContent().build()
    }

    /** Post a timeline update, optionally changing the status in the same step. Returns the whole order. */
    @PostMapping("/orders/{id}/updates")
    fun addUpdate(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: OrderUpdateRequest
    ): OrderResponse = orderService.addUpdate(id, username, request)

    @PatchMapping("/orders/{id}/status")
    fun updateStatus(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateStatusRequest
    ): OrderResponse = orderService.updateStatus(id, username, request)
}
