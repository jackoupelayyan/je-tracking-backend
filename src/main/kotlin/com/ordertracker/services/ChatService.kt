package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.BadRequestException
import com.ordertracker.exceptions.ForbiddenException
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

/**
 * Internal company chat. Who can read and write:
 * - GENERAL: everyone in the company.
 * - TEAM: the team's members, plus company admins.
 * - DIRECT: only its two people.
 * Clients poll for new messages with `after`.
 */
@Service
@Transactional
class ChatService(
    private val channelRepository: ChatChannelRepository,
    private val messageRepository: ChatMessageRepository,
    private val readRepository: ChatReadRepository,
    private val teamRepository: TeamRepository,
    private val userRepository: UserRepository,
    private val currentUser: CurrentUser
) {
    fun channels(username: String): List<ChannelResponse> {
        val (me, org) = currentUser.orgMember(username)
        ensureGeneralChannel(org)
        teamRepository.findByOrganizationIdOrderByNameAsc(org.id!!).forEach { ensureTeamChannel(it) }
        val reads = readRepository.findByUserId(me.id!!).associate { it.channel.id to it.lastReadAt }

        return channelRepository.findByOrganizationId(org.id)
            .filter { canSee(me, it) }
            .map { it.toResponse(me, reads[it.id]) }
            .sortedWith(
                compareBy<ChannelResponse> { it.type.ordinal }
                    .thenByDescending { if (it.type == ChannelType.DIRECT) it.lastMessage?.createdAt ?: LocalDateTime.MIN else LocalDateTime.MIN }
                    .thenBy { it.name.lowercase() }
            )
    }

    /** Opens (creating if needed) the private conversation with another employee. */
    fun openDirect(username: String, request: OpenDirectRequest): ChannelResponse {
        val (me, org) = currentUser.orgMember(username)
        val otherId = request.userId ?: throw BadRequestException("userId is required")
        if (otherId == me.id) throw BadRequestException("You can't message yourself")
        val other = userRepository.findById(otherId).filter { it.organization?.id == org.id }
            .orElseThrow { NotFoundException("Employee not found") }
        val (a, b) = listOf(me.id!!, other.id!!).sorted()
        val key = "dm:${org.id}:$a:$b"
        val channel = channelRepository.findByChannelKey(key).orElseGet {
            channelRepository.save(
                ChatChannel(organization = org, type = ChannelType.DIRECT, channelKey = key, members = mutableSetOf(me, other))
            )
        }
        val read = readRepository.findByUserIdAndChannelId(me.id, channel.id!!).map { it.lastReadAt }.orElse(null)
        return channel.toResponse(me, read)
    }

    @Transactional(readOnly = true)
    fun messages(username: String, channelId: UUID, after: LocalDateTime?, before: LocalDateTime?, limit: Int): MessagesPage {
        val (me, org) = currentUser.orgMember(username)
        val channel = visibleChannel(me, org, channelId)
        val size = limit.coerceIn(1, 200)
        return when {
            after != null -> {
                val list = messageRepository.after(channel.id!!, after, PageRequest.of(0, size + 1))
                MessagesPage(list.take(size).map { it.toResponse() }, list.size > size)
            }
            else -> {
                val page = PageRequest.of(0, size + 1)
                val list = if (before != null) messageRepository.before(channel.id!!, before, page) else messageRepository.latest(channel.id!!, page)
                MessagesPage(list.take(size).reversed().map { it.toResponse() }, list.size > size)
            }
        }
    }

    fun post(username: String, channelId: UUID, request: PostMessageRequest): ChatMessageResponse {
        val (me, org) = currentUser.orgMember(username)
        val channel = visibleChannel(me, org, channelId)
        val message = messageRepository.save(ChatMessage(channel = channel, author = me, body = request.body.trim()))
        markRead(me, channel, message.createdAt)
        return message.toResponse()
    }

    /** Authors can delete their own messages; company admins can delete any. */
    fun deleteMessage(username: String, messageId: UUID) {
        val (me, org) = currentUser.orgMember(username)
        val message = messageRepository.findWithChannelById(messageId)
            .filter { it.channel.organization.id == org.id }
            .orElseThrow { NotFoundException("Message not found") }
        visibleChannel(me, org, message.channel.id!!)
        if (message.author?.id != me.id && me.role != UserRole.ORG_ADMIN) {
            throw ForbiddenException("You can only delete your own messages")
        }
        messageRepository.delete(message)
    }

    fun markRead(username: String, channelId: UUID) {
        val (me, org) = currentUser.orgMember(username)
        markRead(me, visibleChannel(me, org, channelId), LocalDateTime.now())
    }

    // ── used by teams / employees / companies ───────────────────────────────

    fun ensureTeamChannel(team: Team): ChatChannel =
        channelRepository.findByChannelKey("team:${team.id}").orElseGet {
            channelRepository.save(ChatChannel(organization = team.organization, type = ChannelType.TEAM, channelKey = "team:${team.id}", team = team))
        }

    fun deleteTeamChannel(teamId: UUID) {
        channelRepository.findByTeamId(teamId).forEach { deleteChannel(it) }
    }

    /** Before a person is removed: keep their messages (author cleared), drop their read marks and DM memberships. */
    fun forgetUser(user: AppUser) {
        messageRepository.clearAuthor(user.id!!)
        readRepository.deleteByUserId(user.id)
        channelRepository.findByOrganizationId(user.organization?.id ?: return).forEach { it.members.remove(user) }
    }

    fun deleteAllFor(orgId: UUID) {
        readRepository.deleteByOrganizationId(orgId)
        messageRepository.deleteByOrganizationId(orgId)
        channelRepository.deleteAll(channelRepository.findByOrganizationId(orgId))
        channelRepository.flush()
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun deleteChannel(channel: ChatChannel) {
        readRepository.deleteByChannelId(channel.id!!)
        messageRepository.deleteByChannelId(channel.id)
        channelRepository.delete(channel)
    }

    private fun ensureGeneralChannel(org: Organization): ChatChannel =
        channelRepository.findByChannelKey("general:${org.id}").orElseGet {
            channelRepository.save(ChatChannel(organization = org, type = ChannelType.GENERAL, channelKey = "general:${org.id}"))
        }

    private fun canSee(me: AppUser, channel: ChatChannel): Boolean = when (channel.type) {
        ChannelType.GENERAL -> true
        ChannelType.TEAM -> me.role == UserRole.ORG_ADMIN || channel.team?.members?.any { it.id == me.id } == true
        ChannelType.DIRECT -> channel.members.any { it.id == me.id }
    }

    /** Channels the person can't see answer 404, like orders. */
    private fun visibleChannel(me: AppUser, org: Organization, channelId: UUID): ChatChannel =
        channelRepository.findWithMembersById(channelId)
            .filter { it.organization.id == org.id && canSee(me, it) }
            .orElseThrow { NotFoundException("Conversation not found") }

    private fun markRead(me: AppUser, channel: ChatChannel, at: LocalDateTime) {
        val read = readRepository.findByUserIdAndChannelId(me.id!!, channel.id!!)
            .orElseGet { readRepository.save(ChatRead(user = me, channel = channel, lastReadAt = at)) }
        if (at.isAfter(read.lastReadAt)) read.lastReadAt = at
    }

    private fun ChatChannel.toResponse(me: AppUser, lastReadAt: LocalDateTime?): ChannelResponse {
        val other = if (type == ChannelType.DIRECT) members.firstOrNull { it.id != me.id } else null
        val name = when (type) {
            ChannelType.GENERAL -> "General"
            ChannelType.TEAM -> team?.name ?: "Team"
            ChannelType.DIRECT -> other?.fullName ?: "Former employee"
        }
        val memberCount = when (type) {
            ChannelType.GENERAL -> userRepository.countByOrganizationId(organization.id!!).toInt()
            ChannelType.TEAM -> team?.members?.size ?: 0
            ChannelType.DIRECT -> members.size
        }
        // Someone who never opened a channel only counts messages since they joined the company.
        val since = lastReadAt ?: me.createdAt
        return ChannelResponse(
            id = id!!,
            type = type,
            name = name,
            teamId = team?.id,
            directUser = other?.let { UserSummary(it.id!!, it.fullName, it.username) },
            memberCount = memberCount,
            unread = messageRepository.countUnread(id, since, me.id!!),
            lastMessage = messageRepository.latest(id, PageRequest.of(0, 1)).firstOrNull()?.toResponse()
        )
    }

    private fun ChatMessage.toResponse() =
        ChatMessageResponse(id!!, channel.id!!, author?.id, author?.fullName, body, createdAt)
}
