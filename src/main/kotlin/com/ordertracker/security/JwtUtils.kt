package com.ordertracker.security

import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.Date
import javax.crypto.SecretKey

@Component
class JwtUtils(
    @Value("\${app.jwt.secret}") jwtSecret: String,
    @Value("\${app.jwt.expiration-ms}") private val jwtExpirationMs: Long
) {
    init {
        require(jwtSecret.toByteArray().size >= 32) { "app.jwt.secret (JWT_SECRET) must be at least 32 bytes" }
    }

    private val key: SecretKey = Keys.hmacShaKeyFor(jwtSecret.toByteArray())

    fun expiryFromNow(): LocalDateTime = LocalDateTime.now().plusNanos(jwtExpirationMs * 1_000_000)

    fun generateToken(username: String, role: String, orgName: String?): String {
        val claims = mutableMapOf<String, Any>("role" to role)
        orgName?.let { claims["orgName"] = it }
        return Jwts.builder()
            .subject(username)
            .claims(claims)
            .issuedAt(Date())
            .expiration(Date(System.currentTimeMillis() + jwtExpirationMs))
            .signWith(key)
            .compact()
    }

    /** Returns the claims of a valid, unexpired token, or null. */
    fun parse(token: String): Claims? = try {
        Jwts.parser().verifyWith(key).build().parseSignedClaims(token).payload
    } catch (e: Exception) {
        null
    }
}
