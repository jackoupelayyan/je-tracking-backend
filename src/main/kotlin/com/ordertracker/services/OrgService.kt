package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.ConflictException
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.context.annotation.Lazy
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** Super admin view of companies. */
@Service
@Transactional
class OrgService(
    private val orgRepository: OrganizationRepository,
    private val orderRepository: OrderRepository,
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    @Lazy private val employeeService: EmployeeService,
    private val teamRepository: TeamRepository,
    @Lazy private val chatService: ChatService,
    private val notificationRepository: NotificationRepository
) {
    fun createOrg(request: CreateOrgRequest): OrgResponse {
        val adminUsername = request.adminUsername.trim()
        if (userRepository.existsByUsername(adminUsername)) {
            throw ConflictException("Username '$adminUsername' is already taken")
        }
        val org = orgRepository.save(
            Organization(name = request.name.trim(), contactEmail = request.contactEmail.clean(), phone = request.phone.clean())
        )
        userRepository.save(
            AppUser(
                username = adminUsername,
                passwordHash = passwordEncoder.encode(request.adminPassword),
                fullName = request.adminFullName.trim(),
                email = request.contactEmail.clean(),
                role = UserRole.ORG_ADMIN,
                organization = org
            )
        )
        return toResponse(org)
    }

    @Transactional(readOnly = true)
    fun getAllOrgs(): List<OrgResponse> = orgRepository.findAllByOrderByCreatedAtDesc().map { toResponse(it) }

    fun updateOrg(id: UUID, request: UpdateOrgRequest): OrgResponse = applyUpdate(findOrg(id), request)

    @Transactional(readOnly = true)
    fun employees(orgId: UUID): List<EmployeeResponse> = employeeService.employeesOf(findOrg(orgId).id!!)

    /** E.g. to add another admin to a company that lost access to its only admin account. */
    fun addUser(orgId: UUID, request: CreateEmployeeRequest): EmployeeResponse {
        val org = findOrg(orgId)
        val user = employeeService.createEmployee(org, request)
        return employeeService.employeesOf(org.id!!).first { it.id == user.id }
    }

    fun resetUserPassword(userId: UUID, request: ResetPasswordRequest) {
        findOrgUser(userId).passwordHash = passwordEncoder.encode(request.newPassword)
    }

    fun setUserActive(userId: UUID, active: Boolean) {
        findOrgUser(userId).active = active
    }

    /** Deletes the company with all its orders, chat, teams and employees. */
    fun deleteOrg(id: UUID) {
        val org = findOrg(id)
        chatService.deleteAllFor(org.id!!)
        notificationRepository.deleteByOrganizationId(org.id)
        orderRepository.deleteAll(orderRepository.findByOrganizationId(org.id))
        orderRepository.flush()
        teamRepository.deleteAll(teamRepository.findByOrganizationIdOrderByNameAsc(org.id))
        teamRepository.flush()
        userRepository.deleteByOrganizationId(org.id)
        orgRepository.delete(org)
    }

    fun applyUpdate(org: Organization, request: UpdateOrgRequest): OrgResponse {
        org.name = request.name.trim()
        org.contactEmail = request.contactEmail.clean()
        org.phone = request.phone.clean()
        org.address = request.address.clean()
        return toResponse(org)
    }

    fun toResponse(org: Organization) = OrgResponse(
        id = org.id!!,
        name = org.name,
        contactEmail = org.contactEmail,
        phone = org.phone,
        address = org.address,
        createdAt = org.createdAt,
        orderCount = orderRepository.countByOrganizationId(org.id),
        activeOrderCount = orderRepository.countActiveByOrganizationId(org.id),
        employeeCount = userRepository.countByOrganizationId(org.id),
        active = org.isActive,
        maxEmployees = org.maxEmployees,
        features = org.enabledFeatures
    )

    fun updateSettings(id: UUID, request: OrgSettingsRequest): OrgResponse {
        val org = findOrg(id)
        org.active = request.active
        org.maxEmployees = request.maxEmployees
        org.disabledFeatures.clear()
        org.disabledFeatures.addAll(Feature.entries.filter { it !in request.features })
        return toResponse(org)
    }

    private fun findOrg(id: UUID): Organization =
        orgRepository.findById(id).orElseThrow { NotFoundException("Organization not found") }

    /** Super admin may manage company accounts, never another super admin. */
    private fun findOrgUser(userId: UUID): AppUser =
        userRepository.findById(userId).filter { it.role.isOrgMember }
            .orElseThrow { NotFoundException("User not found") }

    private fun String?.clean(): String? = this?.trim()?.ifBlank { null }
}
