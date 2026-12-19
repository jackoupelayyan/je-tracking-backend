package com.ordertracker.security

import com.ordertracker.repositories.UserRepository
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
    private val userRepository: UserRepository
) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val authHeader = request.getHeader("Authorization")
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            val claims = jwtUtils.parse(authHeader.substring(7))
            // The account must still exist and be active: deleting or deactivating someone
            // ends their access at once. The role comes from the database, not the token.
            val user = claims?.subject?.let { userRepository.findByUsername(it).orElse(null) }
            // A suspended company's people lose access too.
            if (user != null && user.active && user.organization?.isActive != false) {
                val authorities = buildList {
                    add(SimpleGrantedAuthority("ROLE_${user.role.name}"))
                    if (user.role.isOrgMember) add(SimpleGrantedAuthority("ROLE_ORG"))
                }
                val auth = UsernamePasswordAuthenticationToken(user.username, null, authorities)
                auth.details = WebAuthenticationDetailsSource().buildDetails(request)
                SecurityContextHolder.getContext().authentication = auth
            }
        }
        filterChain.doFilter(request, response)
    }
}
