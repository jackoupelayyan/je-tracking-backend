package com.ordertracker.security

import com.ordertracker.repositories.OrganizationRepository
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

@Component
class JwtAuthFilter(
    private val jwtUtils: JwtUtils,
    private val orgRepository: OrganizationRepository
) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val authHeader = request.getHeader("Authorization")
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            val claims = jwtUtils.parse(authHeader.substring(7))
            // The account must still exist: a deleted organization's token stops working at once.
            // Its role is read from the database, not trusted from the token.
            val org = claims?.subject?.let { orgRepository.findByUsername(it).orElse(null) }
            if (org != null) {
                val auth = UsernamePasswordAuthenticationToken(
                    org.username, null, listOf(SimpleGrantedAuthority("ROLE_${org.role.name}"))
                )
                auth.details = WebAuthenticationDetailsSource().buildDetails(request)
                SecurityContextHolder.getContext().authentication = auth
            }
        }
        filterChain.doFilter(request, response)
    }
}
