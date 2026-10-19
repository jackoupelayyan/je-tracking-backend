package com.ordertracker.dto

import com.ordertracker.models.OrderStatus
import java.time.LocalDateTime
import java.util.UUID

// ── Auth ──────────────────────────────────────────────────────────────────────

data class LoginRequest(
    val username: String,
    val password: String
)

data class LoginResponse(
    val token: String,
    val role: String,
    val orgName: String?
)

// ── Organization ──────────────────────────────────────────────────────────────

data class CreateOrgRequest(
    val name: String,
    val username: String,
    val password: String
)

data class OrgResponse(
    val id: UUID,
    val name: String,
    val username: String,
    val createdAt: LocalDateTime
)

// ── Order ─────────────────────────────────────────────────────────────────────

data class CreateOrderRequest(
    val customerName: String,
    val customerPhone: String? = null,
    val origin: String,
    val destination: String,
    val description: String? = null
)

data class UpdateStatusRequest(
    val status: OrderStatus
)

data class OrderUpdateRequest(
    val message: String,
    val location: String? = null
)

data class OrderUpdateResponse(
    val id: UUID,
    val message: String,
    val location: String?,
    val createdAt: LocalDateTime
)

data class OrderResponse(
    val id: UUID,
    val trackingNumber: String,
    val organizationName: String,
    val customerName: String,
    val customerPhone: String?,
    val origin: String,
    val destination: String,
    val description: String?,
    val status: OrderStatus,
    val createdAt: LocalDateTime,
    val updates: List<OrderUpdateResponse>
)
