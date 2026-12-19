package com.ordertracker.controllers

import com.ordertracker.dto.*
import com.ordertracker.services.AuthService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/auth")
class AuthController(private val authService: AuthService) {

    @PostMapping("/login")
    fun login(@Valid @RequestBody request: LoginRequest): LoginResponse = authService.login(request)

    @GetMapping("/me")
    fun me(@AuthenticationPrincipal username: String): MeResponse = authService.me(username)

    @PutMapping("/me")
    fun updateProfile(@AuthenticationPrincipal username: String, @Valid @RequestBody request: UpdateProfileRequest): MeResponse =
        authService.updateProfile(username, request)

    @PostMapping("/change-password")
    fun changePassword(
        @AuthenticationPrincipal username: String,
        @Valid @RequestBody request: ChangePasswordRequest
    ): ResponseEntity<Void> {
        authService.changePassword(username, request)
        return ResponseEntity.noContent().build()
    }
}
