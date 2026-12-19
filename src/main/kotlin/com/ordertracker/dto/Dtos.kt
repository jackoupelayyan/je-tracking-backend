package com.ordertracker.dto

import com.ordertracker.models.OrderStatus
import com.ordertracker.models.UserRole
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

private const val USERNAME_RULE = "^[a-zA-Z0-9_.-]{3,40}$"
private const val USERNAME_MSG = "must be 3-40 letters, digits, '.', '_' or '-'"

// ── Auth / profile ────────────────────────────────────────────────────────────

data class LoginRequest(
    @field:NotBlank(message = "is required") val username: String = "",
    @field:NotBlank(message = "is required") val password: String = ""
)

data class LoginResponse(
    val token: String,
    val role: UserRole,
    val orgName: String?,
    val username: String,
    val fullName: String,
    val expiresAt: LocalDateTime
)

data class MeResponse(
    val id: UUID,
    val username: String,
    val fullName: String,
    val email: String?,
    val phone: String?,
    val role: UserRole,
    val orgId: UUID?,
    val orgName: String?
)

data class UpdateProfileRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val fullName: String = "",
    @field:Email(message = "must be a valid email") val email: String? = null,
    @field:Size(max = 40) val phone: String? = null
)

data class ChangePasswordRequest(
    @field:NotBlank(message = "is required") val currentPassword: String = "",
    @field:Size(min = 8, max = 128, message = "must be at least 8 characters") val newPassword: String = ""
)

data class ResetPasswordRequest(
    @field:Size(min = 8, max = 128, message = "must be at least 8 characters") val newPassword: String = ""
)

// ── Organization (company) ────────────────────────────────────────────────────

data class CreateOrgRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val name: String = "",
    @field:Email(message = "must be a valid email") val contactEmail: String? = null,
    @field:Size(max = 40) val phone: String? = null,
    // The company's first administrator account.
    @field:NotBlank(message = "is required") @field:Size(max = 120) val adminFullName: String = "",
    @field:Pattern(regexp = USERNAME_RULE, message = USERNAME_MSG) val adminUsername: String = "",
    @field:Size(min = 8, max = 128, message = "must be at least 8 characters") val adminPassword: String = ""
)

data class UpdateOrgRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val name: String = "",
    @field:Email(message = "must be a valid email") val contactEmail: String? = null,
    @field:Size(max = 40) val phone: String? = null,
    @field:Size(max = 300) val address: String? = null
)

data class OrgResponse(
    val id: UUID,
    val name: String,
    val contactEmail: String?,
    val phone: String?,
    val address: String?,
    val createdAt: LocalDateTime,
    val orderCount: Long,
    val activeOrderCount: Long,
    val employeeCount: Long
)

// ── Employees ─────────────────────────────────────────────────────────────────

data class CreateEmployeeRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val fullName: String = "",
    @field:Pattern(regexp = USERNAME_RULE, message = USERNAME_MSG) val username: String = "",
    @field:Size(min = 8, max = 128, message = "must be at least 8 characters") val password: String = "",
    @field:Email(message = "must be a valid email") val email: String? = null,
    @field:Size(max = 40) val phone: String? = null,
    val role: UserRole = UserRole.DRIVER
)

data class UpdateEmployeeRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val fullName: String = "",
    @field:Email(message = "must be a valid email") val email: String? = null,
    @field:Size(max = 40) val phone: String? = null,
    val role: UserRole = UserRole.DRIVER,
    val active: Boolean = true
)

data class EmployeeResponse(
    val id: UUID,
    val username: String,
    val fullName: String,
    val email: String?,
    val phone: String?,
    val role: UserRole,
    val active: Boolean,
    val createdAt: LocalDateTime,
    val lastLoginAt: LocalDateTime?,
    /** Orders assigned to them that aren't delivered or cancelled yet. */
    val activeAssigned: Long,
    /** Orders assigned to them that were delivered. */
    val delivered: Long,
    val updatesPosted: Long
)

data class UserSummary(val id: UUID, val fullName: String, val username: String)

// ── Order ─────────────────────────────────────────────────────────────────────

data class CreateOrderRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 120) val customerName: String = "",
    @field:Size(max = 40) val customerPhone: String? = null,
    @field:Email(message = "must be a valid email") val customerEmail: String? = null,
    @field:NotBlank(message = "is required") @field:Size(max = 200) val origin: String = "",
    @field:NotBlank(message = "is required") @field:Size(max = 200) val destination: String = "",
    @field:Size(max = 2000) val description: String? = null,
    val estimatedDelivery: LocalDate? = null,
    /** Employee to assign; null leaves it unassigned. */
    val assignedToId: UUID? = null
)

/** Same shape as create; every field is replaced. */
typealias UpdateOrderRequest = CreateOrderRequest

data class AssignRequest(val userId: UUID? = null)

data class UpdateStatusRequest(
    val status: OrderStatus,
    @field:Size(max = 2000) val message: String? = null,
    @field:Size(max = 200) val location: String? = null
)

data class OrderUpdateRequest(
    @field:NotBlank(message = "is required") @field:Size(max = 2000) val message: String = "",
    @field:Size(max = 200) val location: String? = null,
    /** Optional: change the order status in the same step. */
    val status: OrderStatus? = null,
    /** True for a note only the company sees. Can't be combined with a status change. */
    val internalNote: Boolean = false
)

data class OrderUpdateResponse(
    val id: UUID,
    val message: String,
    val location: String?,
    val status: OrderStatus?,
    val internalNote: Boolean,
    val authorName: String?,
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
    val assignedTo: UserSummary?,
    val createdByName: String?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val updates: List<OrderUpdateResponse>
)

data class PublicUpdateResponse(
    val id: UUID,
    val message: String,
    val location: String?,
    val status: OrderStatus?,
    val createdAt: LocalDateTime
)

/**
 * What anyone with a tracking number can see. Leaves out the customer's phone and email,
 * shortens their name, hides internal notes and never names employees.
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
    val updates: List<PublicUpdateResponse>
)

data class ActivityResponse(
    val id: UUID,
    val message: String,
    val location: String?,
    val status: OrderStatus?,
    val internalNote: Boolean,
    val authorName: String?,
    val createdAt: LocalDateTime,
    val orderId: UUID,
    val trackingNumber: String,
    val customerName: String
)

// ── Stats ─────────────────────────────────────────────────────────────────────

data class OrgStatsResponse(
    val total: Long,
    val byStatus: Map<OrderStatus, Long>,
    val createdLast7Days: Long,
    val deliveredLast7Days: Long,
    /** Active orders nobody is assigned to (always 0 for drivers, who only see their own). */
    val unassignedActive: Long
)

data class AdminStatsResponse(
    val totalOrganizations: Long,
    val totalUsers: Long,
    val totalOrders: Long,
    val byStatus: Map<OrderStatus, Long>,
    val createdLast7Days: Long
)
