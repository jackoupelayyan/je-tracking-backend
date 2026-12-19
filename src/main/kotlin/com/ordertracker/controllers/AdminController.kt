package com.ordertracker.controllers

import com.ordertracker.dto.*
import com.ordertracker.models.OrderStatus
import com.ordertracker.services.OrderService
import com.ordertracker.services.OrgService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/admin")
class AdminController(
    private val orgService: OrgService,
    private val orderService: OrderService
) {
    @GetMapping("/stats")
    fun stats(): AdminStatsResponse = orderService.adminStats()

    @PostMapping("/orgs")
    fun createOrg(@Valid @RequestBody request: CreateOrgRequest): ResponseEntity<OrgResponse> =
        ResponseEntity.status(201).body(orgService.createOrg(request))

    @GetMapping("/orgs")
    fun getAllOrgs(): List<OrgResponse> = orgService.getAllOrgs()

    @PutMapping("/orgs/{id}")
    fun updateOrg(@PathVariable id: UUID, @Valid @RequestBody request: UpdateOrgRequest): OrgResponse =
        orgService.updateOrg(id, request)

    /** Suspend / reactivate, employee limit, and which features the company can use. */
    @PutMapping("/orgs/{id}/settings")
    fun updateSettings(@PathVariable id: UUID, @Valid @RequestBody request: OrgSettingsRequest): OrgResponse =
        orgService.updateSettings(id, request)

    @DeleteMapping("/orgs/{id}")
    fun deleteOrg(@PathVariable id: UUID): ResponseEntity<Void> {
        orgService.deleteOrg(id)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/orgs/{id}/users")
    fun orgUsers(@PathVariable id: UUID): List<EmployeeResponse> = orgService.employees(id)

    @PostMapping("/orgs/{id}/users")
    fun addOrgUser(@PathVariable id: UUID, @Valid @RequestBody request: CreateEmployeeRequest): ResponseEntity<EmployeeResponse> =
        ResponseEntity.status(201).body(orgService.addUser(id, request))

    @PatchMapping("/users/{id}/password")
    fun resetPassword(@PathVariable id: UUID, @Valid @RequestBody request: ResetPasswordRequest): ResponseEntity<Void> {
        orgService.resetUserPassword(id, request)
        return ResponseEntity.noContent().build()
    }

    @PatchMapping("/users/{id}/active")
    fun setActive(@PathVariable id: UUID, @RequestBody body: Map<String, Boolean>): ResponseEntity<Void> {
        orgService.setUserActive(id, body["active"] ?: true)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/orders")
    fun getAllOrders(
        @RequestParam(required = false) status: OrderStatus?,
        @RequestParam(required = false) q: String?
    ): List<OrderResponse> = orderService.getAllOrders(status, q)
}
