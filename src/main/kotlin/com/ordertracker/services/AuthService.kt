package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.BadRequestException
import com.ordertracker.exceptions.UnauthorizedException
import com.ordertracker.models.UserRole
import com.ordertracker.repositories.OrganizationRepository
import com.ordertracker.security.JwtUtils
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AuthService(
    private val orgRepository: OrganizationRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtUtils: JwtUtils
) {
    fun login(request: LoginRequest): LoginResponse {
        val org = orgRepository.findByUsername(request.username.trim())
            .filter { passwordEncoder.matches(request.password, it.passwordHash) }
            .orElseThrow { UnauthorizedException("Invalid username or password") }

        val orgName = if (org.role == UserRole.ORG) org.name else null
        val token = jwtUtils.generateToken(org.username, org.role.name, orgName)
        return LoginResponse(token, org.role.name, orgName, org.username, jwtUtils.expiryFromNow())
    }

    fun me(username: String): MeResponse {
        val org = orgRepository.findByUsername(username)
            .orElseThrow { UnauthorizedException("Account no longer exists") }
        return MeResponse(org.username, org.role.name, if (org.role == UserRole.ORG) org.name else null, org.contactEmail)
    }

    @Transactional
    fun changePassword(username: String, request: ChangePasswordRequest) {
        val org = orgRepository.findByUsername(username)
            .orElseThrow { UnauthorizedException("Account no longer exists") }
        if (!passwordEncoder.matches(request.currentPassword, org.passwordHash)) {
            throw BadRequestException("Current password is incorrect")
        }
        if (request.currentPassword == request.newPassword) {
            throw BadRequestException("New password must be different from the current one")
        }
        org.passwordHash = passwordEncoder.encode(request.newPassword)
    }
}
