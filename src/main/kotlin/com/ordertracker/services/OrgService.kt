package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.ConflictException
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional
class OrgService(
    private val orgRepository: OrganizationRepository,
    private val orderRepository: OrderRepository,
    private val passwordEncoder: PasswordEncoder
) {
    fun createOrg(request: CreateOrgRequest): OrgResponse {
        val username = request.username.trim()
        if (orgRepository.existsByUsername(username)) {
            throw ConflictException("Username '$username' is already taken")
        }
        val org = Organization(
            name = request.name.trim(),
            username = username,
            passwordHash = passwordEncoder.encode(request.password),
            contactEmail = request.contactEmail?.trim()?.ifBlank { null },
            role = UserRole.ORG
        )
        return orgRepository.save(org).toResponse()
    }

    @Transactional(readOnly = true)
    fun getAllOrgs(): List<OrgResponse> =
        orgRepository.findByRoleOrderByCreatedAtDesc(UserRole.ORG).map { it.toResponse() }

    fun updateOrg(id: UUID, request: UpdateOrgRequest): OrgResponse {
        val org = findOrg(id)
        org.name = request.name.trim()
        org.contactEmail = request.contactEmail?.trim()?.ifBlank { null }
        return org.toResponse()
    }

    fun resetPassword(id: UUID, request: ResetPasswordRequest) {
        findOrg(id).passwordHash = passwordEncoder.encode(request.newPassword)
    }

    fun deleteOrg(id: UUID) {
        orgRepository.delete(findOrg(id))
    }

    /** Only ORG accounts are managed here; the super admin can't be edited or deleted through it. */
    private fun findOrg(id: UUID): Organization =
        orgRepository.findById(id)
            .filter { it.role == UserRole.ORG }
            .orElseThrow { NotFoundException("Organization not found") }

    private fun Organization.toResponse() = OrgResponse(
        id = id!!,
        name = name,
        username = username,
        contactEmail = contactEmail,
        createdAt = createdAt,
        orderCount = orderRepository.countByOrganizationId(id),
        activeOrderCount = orderRepository.countActiveByOrganizationId(id)
    )
}
