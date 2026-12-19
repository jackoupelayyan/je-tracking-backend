package com.ordertracker.controllers

import com.ordertracker.dto.*
import com.ordertracker.models.OrderStatus
import com.ordertracker.services.OrderService
import com.ordertracker.services.TeamService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

/** Everything a company employee does. Per-role rules are enforced in the services. */
@RestController
@RequestMapping("/api/org")
class OrgController(
    private val orderService: OrderService,
    private val teamService: TeamService
) {
    // ── Orders ───────────────────────────────────────────────────────────────

    @GetMapping("/stats")
    fun stats(@AuthenticationPrincipal username: String): OrgStatsResponse = orderService.orgStats(username)

    @GetMapping("/activity")
    fun activity(@AuthenticationPrincipal username: String, @RequestParam(defaultValue = "50") limit: Int): List<ActivityResponse> =
        orderService.activity(username, limit)

    @GetMapping("/orders")
    fun getOrders(
        @AuthenticationPrincipal username: String,
        @RequestParam(required = false) status: OrderStatus?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) assignee: String?
    ): List<OrderResponse> = orderService.getOrdersForUser(username, status, q, assignee)

    @PostMapping("/orders")
    fun createOrder(@AuthenticationPrincipal username: String, @Valid @RequestBody request: CreateOrderRequest): ResponseEntity<OrderResponse> =
        ResponseEntity.status(201).body(orderService.createOrder(username, request))

    @GetMapping("/orders/{id}")
    fun getOrder(@AuthenticationPrincipal username: String, @PathVariable id: UUID): OrderResponse =
        orderService.getOrderForUser(id, username)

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

    @PatchMapping("/orders/{id}/assign")
    fun assign(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @RequestBody request: AssignRequest): OrderResponse =
        orderService.assign(id, username, request)

    /** Post a timeline update (or internal note), optionally changing the status in the same step. */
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

    // ── Team ─────────────────────────────────────────────────────────────────

    @GetMapping("/team")
    fun team(@AuthenticationPrincipal username: String): List<EmployeeResponse> = teamService.list(username)

    @PostMapping("/team")
    fun addEmployee(@AuthenticationPrincipal username: String, @Valid @RequestBody request: CreateEmployeeRequest): ResponseEntity<EmployeeResponse> =
        ResponseEntity.status(201).body(teamService.create(username, request))

    @PutMapping("/team/{id}")
    fun updateEmployee(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateEmployeeRequest
    ): EmployeeResponse = teamService.update(username, id, request)

    @PatchMapping("/team/{id}/password")
    fun resetEmployeePassword(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: ResetPasswordRequest
    ): ResponseEntity<Void> {
        teamService.resetPassword(username, id, request)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("/team/{id}")
    fun deleteEmployee(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        teamService.delete(username, id)
        return ResponseEntity.noContent().build()
    }

    // ── Company profile ──────────────────────────────────────────────────────

    @GetMapping("/company")
    fun company(@AuthenticationPrincipal username: String): OrgResponse = teamService.company(username)

    @PutMapping("/company")
    fun updateCompany(@AuthenticationPrincipal username: String, @Valid @RequestBody request: UpdateOrgRequest): OrgResponse =
        teamService.updateCompany(username, request)
}
