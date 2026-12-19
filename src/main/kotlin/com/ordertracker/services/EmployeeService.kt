package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.BadRequestException
import com.ordertracker.exceptions.ConflictException
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** Employees of one company, and the company's own profile. */
@Service
@Transactional
class EmployeeService(
    private val userRepository: UserRepository,
    private val orderRepository: OrderRepository,
    private val updateRepository: OrderUpdateRepository,
    private val orgRepository: OrganizationRepository,
    private val passwordEncoder: PasswordEncoder,
    private val currentUser: CurrentUser,
    private val orgService: OrgService,
    private val teamRepository: TeamRepository,
    private val chatService: ChatService,
    private val notificationRepository: NotificationRepository
) {
    /** Every member can see the team (dispatchers need it to assign drivers). */
    @Transactional(readOnly = true)
    fun list(username: String): List<EmployeeResponse> {
        val (_, org) = currentUser.orgMember(username)
        return employeesOf(org.id!!)
    }

    fun create(username: String, request: CreateEmployeeRequest): EmployeeResponse {
        val (_, org) = currentUser.teamManager(username)
        val user = createEmployee(org, request)
        return employeesOf(org.id!!).first { it.id == user.id }
    }

    fun update(username: String, userId: UUID, request: UpdateEmployeeRequest): EmployeeResponse {
        val (me, org) = currentUser.teamManager(username)
        val user = findMember(org, userId)
        requireOrgRole(request.role)
        if (user.id == me.id && (request.role != user.role || !request.active)) {
            throw BadRequestException("You can't change your own role or deactivate yourself")
        }
        val losesAdmin = user.role == UserRole.ORG_ADMIN && user.active && (request.role != UserRole.ORG_ADMIN || !request.active)
        if (losesAdmin) requireAnotherAdmin(org)
        user.fullName = request.fullName.trim()
        user.email = request.email.clean()
        user.phone = request.phone.clean()
        if (request.active && !user.active) requireSeat(org)
        user.role = request.role
        user.active = request.active
        return employeesOf(org.id!!).first { it.id == user.id }
    }

    fun resetPassword(username: String, userId: UUID, request: ResetPasswordRequest) {
        val (_, org) = currentUser.teamManager(username)
        findMember(org, userId).passwordHash = passwordEncoder.encode(request.newPassword)
    }

    fun delete(username: String, userId: UUID) {
        val (me, org) = currentUser.teamManager(username)
        val user = findMember(org, userId)
        if (user.id == me.id) throw BadRequestException("You can't delete your own account")
        if (user.role == UserRole.ORG_ADMIN && user.active) requireAnotherAdmin(org)
        deleteUser(user)
    }

    @Transactional(readOnly = true)
    fun company(username: String): OrgResponse = orgService.toResponse(currentUser.orgMember(username).second)

    fun updateCompany(username: String, request: UpdateOrgRequest): OrgResponse {
        val (_, org) = currentUser.teamManager(username)
        return orgService.applyUpdate(org, request)
    }

    // ── shared with the super admin ─────────────────────────────────────────

    fun createEmployee(org: Organization, request: CreateEmployeeRequest): AppUser {
        requireOrgRole(request.role)
        requireSeat(org)
        val uname = request.username.trim()
        if (userRepository.existsByUsername(uname)) throw ConflictException("Username '$uname' is already taken")
        return userRepository.save(
            AppUser(
                username = uname,
                passwordHash = passwordEncoder.encode(request.password),
                fullName = request.fullName.trim(),
                email = request.email.clean(),
                phone = request.phone.clean(),
                role = request.role,
                organization = org
            )
        )
    }

    /** Removes a person but keeps the orders, history and chat messages they touched. */
    fun deleteUser(user: AppUser) {
        user.organization?.id?.let { orgId ->
            teamRepository.findByOrganizationIdOrderByNameAsc(orgId).forEach { it.members.remove(user) }
        }
        chatService.forgetUser(user)
        notificationRepository.deleteByUserId(user.id!!)
        orderRepository.clearAssignee(user.id!!)
        orderRepository.clearCreatedBy(user.id)
        updateRepository.clearAuthor(user.id)
        userRepository.delete(user)
    }

    @Transactional(readOnly = true)
    fun employeesOf(orgId: UUID): List<EmployeeResponse> {
        val orders = orderRepository.findByOrganizationId(orgId)
        val updates = updateRepository.countByAuthorForOrg(orgId).associate { it.authorId to it.count }
        val teams = teamRepository.findByOrganizationIdOrderByNameAsc(orgId)
        return userRepository.findByOrganizationIdOrderByFullNameAsc(orgId).map { u ->
            val mine = orders.filter { it.assignedTo?.id == u.id }
            EmployeeResponse(
                id = u.id!!, username = u.username, fullName = u.fullName, email = u.email, phone = u.phone,
                role = u.role, active = u.active, createdAt = u.createdAt, lastLoginAt = u.lastLoginAt,
                activeAssigned = mine.count { !it.status.isTerminal }.toLong(),
                delivered = mine.count { it.status == OrderStatus.DELIVERED }.toLong(),
                updatesPosted = updates[u.id] ?: 0,
                teams = teams.filter { t -> t.members.any { it.id == u.id } }.map { TeamSummary(it.id!!, it.name) }
            )
        }
    }

    fun findMember(org: Organization, userId: UUID): AppUser =
        userRepository.findById(userId)
            .filter { it.organization?.id == org.id }
            .orElseThrow { NotFoundException("Employee not found") }

    /** Active employees can't exceed the company's limit set by the super admin. */
    private fun requireSeat(org: Organization) {
        val max = org.maxEmployees ?: return
        val activeCount = userRepository.findByOrganizationIdOrderByFullNameAsc(org.id!!).count { it.active }
        if (activeCount >= max) throw BadRequestException("Your company's plan allows up to $max active employees")
    }

    private fun requireOrgRole(role: UserRole) {
        if (!role.isOrgMember) throw BadRequestException("Role must be ORG_ADMIN, DISPATCHER or DRIVER")
    }

    private fun requireAnotherAdmin(org: Organization) {
        if (userRepository.countByOrganizationIdAndRoleAndActiveTrue(org.id!!, UserRole.ORG_ADMIN) <= 1) {
            throw BadRequestException("A company needs at least one active admin")
        }
    }

    private fun String?.clean(): String? = this?.trim()?.ifBlank { null }
}
