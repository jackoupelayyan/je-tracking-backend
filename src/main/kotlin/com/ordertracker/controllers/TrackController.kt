package com.ordertracker.controllers

import com.ordertracker.dto.OrderResponse
import com.ordertracker.services.OrderService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/track")
class TrackController(private val orderService: OrderService) {

    @GetMapping("/{trackingNumber}")
    fun track(@PathVariable trackingNumber: String): ResponseEntity<OrderResponse> {
        return try {
            ResponseEntity.ok(orderService.getOrderByTracking(trackingNumber.uppercase()))
        } catch (e: NoSuchElementException) {
            ResponseEntity.notFound().build()
        }
    }
}
