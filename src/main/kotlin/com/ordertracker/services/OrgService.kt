package com.ordertracker.services

import com.ordertracker.dto.*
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
    private val passwordEncoder: PasswordEncoder
) {
    fun createOrg(request: CreateOrgRequest): OrgResponse {
        if (orgRepository.existsByUsername(request.username)) {
            throw IllegalArgumentException("Username '${request.username}' is already taken")
        }
        val org = Organization(
            name = request.name,
            username = request.username,
            passwordHash = passwordEncoder.encode(request.password),
            role = UserRole.ORG
        )
        val saved = orgRepository.save(org)
        return saved.toResponse()
    }

    fun getAllOrgs(): List<OrgResponse> =
        orgRepository.findAll()
            .filter { it.role == UserRole.ORG }
            .map { it.toResponse() }

    fun deleteOrg(id: UUID) {
        orgRepository.deleteById(id)
    }

    private fun Organization.toResponse() = OrgResponse(id, name, username, createdAt)
}
