package com.ordertracker.dto

import com.ordertracker.models.OrderStatus
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

// ── Auth ──────────────────────────────────────────────────────────────────────

data class LoginRequest(
    @field:NotBlank(message = "is required") val username: String = "",
    @field:NotBlank(message = "is required") val password: String = ""
)

data class LoginResponse(
    val token: String,
    val role: String,
    val orgName: String?,
    val username: String,
    val expiresAt: LocalDateTime
)

data class MeResponse(
    val username: String,
    val role: String,
    val orgName: String?,
    val contactEmail: String?
)

data class ChangePasswordRequest(
    @field:NotBlank(message = "is required") val currentPassword: String = "",
    @field:Size(min = 8, max = 128, message = "must be at least 8 characters") val newPassword: String = ""
)

// ── Organization ──────────────────────────────────────────────────────────────

data class CreateOrgRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val name: String = "",
    @field:NotBlank(message = "is required")
    @field:Pattern(regexp = "^[a-zA-Z0-9_.-]{3,40}$", message = "must be 3-40 letters, digits, '.', '_' or '-'")
    val username: String = "",
    @field:Size(min = 8, max = 128, message = "must be at least 8 characters") val password: String = "",
    @field:Email(message = "must be a valid email") val contactEmail: String? = null
)

data class UpdateOrgRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val name: String = "",
    @field:Email(message = "must be a valid email") val contactEmail: String? = null
)

data class ResetPasswordRequest(
    @field:Size(min = 8, max = 128, message = "must be at least 8 characters") val newPassword: String = ""
)

data class OrgResponse(
    val id: UUID,
    val name: String,
    val username: String,
    val contactEmail: String?,
    val createdAt: LocalDateTime,
    val orderCount: Long,
    val activeOrderCount: Long
)

// ── Order ─────────────────────────────────────────────────────────────────────

data class CreateOrderRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val customerName: String = "",
    @field:Size(max = 40) val customerPhone: String? = null,
    @field:Email(message = "must be a valid email") val customerEmail: String? = null,
    @field:NotBlank(message = "is required") @field:Size(max = 200) val origin: String = "",
    @field:NotBlank(message = "is required") @field:Size(max = 200) val destination: String = "",
    @field:Size(max = 2000) val description: String? = null,
    val estimatedDelivery: LocalDate? = null
)

/** Same shape as create; every field is replaced. */
typealias UpdateOrderRequest = CreateOrderRequest

data class UpdateStatusRequest(
    val status: OrderStatus,
    @field:Size(max = 2000) val message: String? = null,
    @field:Size(max = 200) val location: String? = null
)

data class OrderUpdateRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 2000) val message: String = "",
    @field:Size(max = 200) val location: String? = null,
    /** Optional: change the order status in the same step. */
    val status: OrderStatus? = null
)

data class OrderUpdateResponse(
    val id: UUID,
    val message: String,
    val location: String?,
    val status: OrderStatus?,
    val createdAt: LocalDateTime
)

data class OrderResponse(
    val id: UUID,
    val trackingNumber: String,
    val organizationName: String,
    val customerName: String,
    val customerPhone: String?,
    val customerEmail: String?,
    val origin: String,
    val destination: String,
    val description: String?,
    val estimatedDelivery: LocalDate?,
    val status: OrderStatus,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val updates: List<OrderUpdateResponse>
)

/**
 * What anyone with a tracking number can see. Deliberately leaves out the customer's
 * phone and email, and shortens their name, so a guessed code exposes no contact details.
 */
data class PublicOrderResponse(
    val trackingNumber: String,
    val organizationName: String,
    val customerName: String,
    val origin: String,
    val destination: String,
    val description: String?,
    val estimatedDelivery: LocalDate?,
    val status: OrderStatus,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val updates: List<OrderUpdateResponse>
)

// ── Stats ─────────────────────────────────────────────────────────────────────

data class OrgStatsResponse(
    val total: Long,
    val byStatus: Map<OrderStatus, Long>,
    val createdLast7Days: Long,
    val deliveredLast7Days: Long
)

data class AdminStatsResponse(
    val totalOrganizations: Long,
    val totalOrders: Long,
    val byStatus: Map<OrderStatus, Long>,
    val createdLast7Days: Long
)
