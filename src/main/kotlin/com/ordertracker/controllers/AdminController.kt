package com.ordertracker.controllers

import com.ordertracker.dto.*
import com.ordertracker.services.OrgService
import com.ordertracker.services.OrderService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/admin")
class AdminController(
    private val orgService: OrgService,
    private val orderService: OrderService
) {

    @PostMapping("/orgs")
    fun createOrg(@RequestBody request: CreateOrgRequest): ResponseEntity<OrgResponse> {
        return try {
            ResponseEntity.ok(orgService.createOrg(request))
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().build()
        }
    }

    @GetMapping("/orgs")
    fun getAllOrgs(): ResponseEntity<List<OrgResponse>> =
        ResponseEntity.ok(orgService.getAllOrgs())

    @DeleteMapping("/orgs/{id}")
    fun deleteOrg(@PathVariable id: UUID): ResponseEntity<Void> {
        orgService.deleteOrg(id)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/orders")
    fun getAllOrders(): ResponseEntity<List<OrderResponse>> =
        ResponseEntity.ok(orderService.getAllOrders())
}
