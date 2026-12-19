package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.BadRequestException
import com.ordertracker.exceptions.UnauthorizedException
import com.ordertracker.models.AppUser
import com.ordertracker.repositories.UserRepository
import com.ordertracker.security.JwtUtils
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
@Transactional
class AuthService(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtUtils: JwtUtils,
    private val currentUser: CurrentUser
) {
    fun login(request: LoginRequest): LoginResponse {
        val user = userRepository.findByUsername(request.username.trim())
            .filter { passwordEncoder.matches(request.password, it.passwordHash) }
            .orElseThrow { UnauthorizedException("Invalid username or password") }
        if (!user.active) throw UnauthorizedException("This account has been deactivated. Contact your company admin.")
        if (user.organization?.isActive == false) {
            throw UnauthorizedException("Your company's account is suspended. Contact the platform administrator.")
        }

        user.lastLoginAt = LocalDateTime.now()
        val orgName = user.organization?.name
        val token = jwtUtils.generateToken(user.username, user.role.name, orgName)
        return LoginResponse(token, user.role, orgName, user.username, user.fullName, jwtUtils.expiryFromNow())
    }

    @Transactional(readOnly = true)
    fun me(username: String): MeResponse = currentUser.load(username).toMe()

    fun updateProfile(username: String, request: UpdateProfileRequest): MeResponse {
        val user = currentUser.load(username)
        user.fullName = request.fullName.trim()
        user.email = request.email?.trim()?.ifBlank { null }
        user.phone = request.phone?.trim()?.ifBlank { null }
        return user.toMe()
    }

    fun changePassword(username: String, request: ChangePasswordRequest) {
        val user = currentUser.load(username)
        if (!passwordEncoder.matches(request.currentPassword, user.passwordHash)) {
            throw BadRequestException("Current password is incorrect")
        }
        if (request.currentPassword == request.newPassword) {
            throw BadRequestException("New password must be different from the current one")
        }
        user.passwordHash = passwordEncoder.encode(request.newPassword)
    }

    private fun AppUser.toMe() = MeResponse(
        id!!, username, fullName, email, phone, role, organization?.id, organization?.name,
        features = organization?.enabledFeatures ?: emptyList()
    )
}
