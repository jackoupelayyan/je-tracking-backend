package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.ConflictException
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** Teams (groups of employees) inside a company. Everyone can see them; company admins manage them. */
@Service
@Transactional
class TeamService(
    private val teamRepository: TeamRepository,
    private val orderRepository: OrderRepository,
    private val userRepository: UserRepository,
    private val currentUser: CurrentUser,
    private val chatService: ChatService
) {
    @Transactional(readOnly = true)
    fun list(username: String): List<TeamResponse> {
        val (_, org) = currentUser.orgMember(username)
        currentUser.requireFeature(org, Feature.TEAMS)
        val orders = orderRepository.findByOrganizationId(org.id!!)
        return teamRepository.findByOrganizationIdOrderByNameAsc(org.id).map { team ->
            team.toResponse(orders.count { it.team?.id == team.id && !it.status.isTerminal }.toLong())
        }
    }

    fun create(username: String, request: TeamRequest): TeamResponse {
        val (_, org) = currentUser.teamManager(username)
        currentUser.requireFeature(org, Feature.TEAMS)
        val name = request.name.trim()
        if (teamRepository.existsByOrganizationIdAndNameIgnoreCase(org.id!!, name)) {
            throw ConflictException("A team called '$name' already exists")
        }
        val team = teamRepository.save(
            Team(organization = org, name = name, description = request.description.clean(), members = members(org, request.memberIds))
        )
        chatService.ensureTeamChannel(team)
        return team.toResponse(0)
    }

    fun update(username: String, teamId: UUID, request: TeamRequest): TeamResponse {
        val (_, org) = currentUser.teamManager(username)
        currentUser.requireFeature(org, Feature.TEAMS)
        val team = find(org, teamId)
        val name = request.name.trim()
        if (!name.equals(team.name, ignoreCase = true) && teamRepository.existsByOrganizationIdAndNameIgnoreCase(org.id!!, name)) {
            throw ConflictException("A team called '$name' already exists")
        }
        team.name = name
        team.description = request.description.clean()
        team.members.clear()
        team.members.addAll(members(org, request.memberIds))
        val active = orderRepository.findByOrganizationId(org.id!!).count { it.team?.id == team.id && !it.status.isTerminal }
        return team.toResponse(active.toLong())
    }

    /** Orders keep existing (team cleared); the team's chat is deleted. */
    fun delete(username: String, teamId: UUID) {
        val (_, org) = currentUser.teamManager(username)
        val team = find(org, teamId)
        orderRepository.clearTeam(team.id!!)
        chatService.deleteTeamChannel(team.id)
        teamRepository.delete(team)
    }

    fun find(org: Organization, teamId: UUID): Team =
        teamRepository.findById(teamId).filter { it.organization.id == org.id }
            .orElseThrow { NotFoundException("Team not found") }

    private fun members(org: Organization, ids: List<UUID>): MutableSet<AppUser> {
        if (ids.isEmpty()) return mutableSetOf()
        val users = userRepository.findAllById(ids.distinct())
        if (users.size != ids.distinct().size || users.any { it.organization?.id != org.id }) {
            throw NotFoundException("One or more employees were not found")
        }
        return users.toMutableSet()
    }

    private fun Team.toResponse(activeOrders: Long) = TeamResponse(
        id = id!!,
        name = name,
        description = description,
        members = members.sortedBy { it.fullName.lowercase() }.map { UserSummary(it.id!!, it.fullName, it.username) },
        activeOrders = activeOrders,
        createdAt = createdAt
    )

    private fun String?.clean(): String? = this?.trim()?.ifBlank { null }
}
