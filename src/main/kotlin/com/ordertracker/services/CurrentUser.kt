package com.ordertracker.services

import com.ordertracker.exceptions.ForbiddenException
import com.ordertracker.exceptions.UnauthorizedException
import com.ordertracker.models.AppUser
import com.ordertracker.models.Feature
import com.ordertracker.models.Organization
import com.ordertracker.repositories.UserRepository
import org.springframework.stereotype.Component

/** Loads the signed-in person and checks what they may do. */
@Component
class CurrentUser(private val userRepository: UserRepository) {
    fun load(username: String): AppUser =
        userRepository.findByUsername(username)
            .filter { it.active }
            .orElseThrow { UnauthorizedException("Account no longer exists") }

    fun orgMember(username: String): Pair<AppUser, Organization> {
        val user = load(username)
        val org = user.organization ?: throw ForbiddenException("Only company accounts can do this")
        if (!org.isActive) throw ForbiddenException("Your company's account is suspended")
        return user to org
    }

    /** Throws 403 when the super admin switched [feature] off for this company. */
    fun requireFeature(org: Organization, feature: Feature) {
        if (!org.has(feature)) throw ForbiddenException("${featureLabel(feature)} is turned off for your company")
    }

    private fun featureLabel(f: Feature) = f.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

    fun orderManager(username: String): Pair<AppUser, Organization> =
        orgMember(username).also { (user, _) ->
            if (!user.role.canManageOrders) throw ForbiddenException("Only admins and dispatchers can do this")
        }

    fun teamManager(username: String): Pair<AppUser, Organization> =
        orgMember(username).also { (user, _) ->
            if (!user.role.canManageTeam) throw ForbiddenException("Only company admins can do this")
        }
}
