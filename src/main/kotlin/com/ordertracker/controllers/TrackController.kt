package com.ordertracker.controllers

import com.ordertracker.dto.PublicOrderResponse
import com.ordertracker.services.OrderService
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/track")
class TrackController(private val orderService: OrderService) {

    @GetMapping("/{trackingNumber}")
    fun track(@PathVariable trackingNumber: String): PublicOrderResponse =
        orderService.getPublicOrder(trackingNumber)
}

@RestController
class HealthController {
    @GetMapping("/api/health")
    fun health() = mapOf("status" to "UP")
}
