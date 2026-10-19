package com.ordertracker.controllers

import com.ordertracker.dto.*
import com.ordertracker.services.OrderService
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/org")
class OrgController(private val orderService: OrderService) {

    @PostMapping("/orders")
    fun createOrder(
        @AuthenticationPrincipal username: String,
        @RequestBody request: CreateOrderRequest
    ): ResponseEntity<OrderResponse> {
        return try {
            ResponseEntity.ok(orderService.createOrder(username, request))
        } catch (e: Exception) {
            ResponseEntity.badRequest().build()
        }
    }

    @GetMapping("/orders")
    fun getMyOrders(@AuthenticationPrincipal username: String): ResponseEntity<List<OrderResponse>> {
        return ResponseEntity.ok(orderService.getOrdersByOrg(username))
    }

    @PostMapping("/orders/{id}/updates")
    fun addUpdate(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @RequestBody request: OrderUpdateRequest
    ): ResponseEntity<OrderUpdateResponse> {
        return try {
            ResponseEntity.ok(orderService.addUpdate(id, username, request))
        } catch (e: Exception) {
            ResponseEntity.badRequest().build()
        }
    }

    @PatchMapping("/orders/{id}/status")
    fun updateStatus(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @RequestBody request: UpdateStatusRequest
    ): ResponseEntity<OrderResponse> {
        return try {
            ResponseEntity.ok(orderService.updateStatus(id, username, request))
        } catch (e: Exception) {
            ResponseEntity.badRequest().build()
        }
    }
}
