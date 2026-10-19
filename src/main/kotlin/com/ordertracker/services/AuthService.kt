package com.ordertracker.services

import com.ordertracker.dto.LoginRequest
import com.ordertracker.dto.LoginResponse
import com.ordertracker.repositories.OrganizationRepository
import com.ordertracker.security.JwtUtils
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service

@Service
class AuthService(
    private val orgRepository: OrganizationRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtUtils: JwtUtils
) {
    fun login(request: LoginRequest): LoginResponse {
        val org = orgRepository.findByUsername(request.username)
            .orElseThrow { IllegalArgumentException("Invalid username or password") }

        if (!passwordEncoder.matches(request.password, org.passwordHash)) {
            throw IllegalArgumentException("Invalid username or password")
        }

        val token = jwtUtils.generateToken(
            username = org.username,
            role = org.role.name,
            orgName = if (org.role.name == "ORG") org.name else null
        )

        return LoginResponse(
            token = token,
            role = org.role.name,
            orgName = if (org.role.name == "ORG") org.name else null
        )
    }
}
