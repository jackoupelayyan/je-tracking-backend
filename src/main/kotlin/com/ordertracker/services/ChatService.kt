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
 * Internal company chat. Who can read / write:
 * - GENERAL: everyone in the company.
 * - ANNOUNCEMENT: everyone reads; only company admins post.
 * - TEAM: the team's members, plus company admins.
 * - GROUP, DIRECT: only their members.
 * Clients poll `since` (largest `updatedAt` seen) to get new and changed messages.
 * Channels a person can't see answer 404.
 */
@Service
@Transactional
class ChatService(
    private val channelRepository: ChatChannelRepository,
    private val messageRepository: ChatMessageRepository,
    private val readRepository: ChatReadRepository,
    private val reactionRepository: ChatReactionRepository,
    private val pollRepository: ChatPollRepository,
    private val voteRepository: PollVoteRepository,
    private val pollCleanup: PollCleanupRepository,
    private val teamRepository: TeamRepository,
    private val userRepository: UserRepository,
    private val currentUser: CurrentUser,
    private val notifications: NotificationService
) {
    private val mentionPattern = Regex("(?<![\\w@])@([A-Za-z0-9_.-]{3,40})")

    // ── channels ─────────────────────────────────────────────────────────────

    fun channels(username: String): List<ChannelResponse> {
        val (me, org) = chatMember(username)
        ensureSystemChannels(org)
        val reads = readRepository.findByUserId(me.id!!).associate { it.channel.id to it.lastReadAt }
        return channelRepository.findByOrganizationId(org.id!!)
            .filter { canSee(me, org, it) }
            .map { it.toResponse(me, org, reads[it.id]) }
            .sortedWith(
                compareBy<ChannelResponse> { it.type.ordinal }
                    .thenByDescending {
                        if (it.type == ChannelType.DIRECT || it.type == ChannelType.GROUP) it.lastMessage?.createdAt ?: LocalDateTime.MIN
                        else LocalDateTime.MIN
                    }
                    .thenBy { it.name.lowercase() }
            )
    }

    /** Opens (creating if needed) the private conversation with another employee. */
    fun openDirect(username: String, request: OpenDirectRequest): ChannelResponse {
        val (me, org) = chatMember(username)
        val otherId = request.userId ?: throw BadRequestException("userId is required")
        if (otherId == me.id) throw BadRequestException("You can't message yourself")
        val other = userRepository.findById(otherId).filter { it.organization?.id == org.id }
            .orElseThrow { NotFoundException("Employee not found") }
        val (a, b) = listOf(me.id!!, other.id!!).sorted()
        val channel = channelRepository.findByChannelKey("dm:${org.id}:$a:$b").orElseGet {
            channelRepository.save(
                ChatChannel(organization = org, type = ChannelType.DIRECT, channelKey = "dm:${org.id}:$a:$b", members = mutableSetOf(me, other))
            )
        }
        return channel.toResponse(me, org, lastRead(me, channel))
    }

    fun createGroup(username: String, request: GroupRequest): ChannelResponse {
        val (me, org) = chatMember(username)
        val members = resolveMembers(org, request.memberIds) + me
        if (members.size < 2) throw BadRequestException("Add at least one other person")
        val channel = channelRepository.save(
            ChatChannel(
                organization = org, type = ChannelType.GROUP, channelKey = "group:${UUID.randomUUID()}",
                name = request.name.trim(), description = request.description.clean(), createdBy = me,
                members = members.toMutableSet()
            )
        )
        notifyAdded(me, channel, members - me)
        return channel.toResponse(me, org, null)
    }

    fun updateGroup(username: String, channelId: UUID, request: GroupRequest): ChannelResponse {
        val (me, org) = chatMember(username)
        val channel = manageableGroup(me, org, channelId)
        val before = channel.members.toSet()
        // The person editing always stays in the group.
        val after = resolveMembers(org, request.memberIds) + me
        channel.name = request.name.trim()
        channel.description = request.description.clean()
        channel.members.clear()
        channel.members.addAll(after)
        notifyAdded(me, channel, after.filter { u -> before.none { it.id == u.id } })
        return channel.toResponse(me, org, lastRead(me, channel))
    }

    fun leaveGroup(username: String, channelId: UUID) {
        val (me, org) = chatMember(username)
        val channel = visibleChannel(me, org, channelId)
        if (channel.type != ChannelType.GROUP) throw BadRequestException("You can only leave groups")
        channel.members.removeIf { it.id == me.id }
        if (channel.members.isEmpty()) deleteChannel(channel)
    }

    fun deleteGroup(username: String, channelId: UUID) {
        val (me, org) = chatMember(username)
        deleteChannel(manageableGroup(me, org, channelId))
    }

    // ── messages ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    fun messages(username: String, channelId: UUID, since: LocalDateTime?, before: LocalDateTime?, limit: Int): MessagesPage {
        val (me, org) = chatMember(username)
        val channel = visibleChannel(me, org, channelId)
        val size = limit.coerceIn(1, 200)
        val page = PageRequest.of(0, size + 1)
        return if (since != null) {
            val list = messageRepository.changedSince(channel.id!!, since, page)
            MessagesPage(toResponses(list.take(size), me), list.size > size)
        } else {
            val list = if (before != null) messageRepository.before(channel.id!!, before, page) else messageRepository.latest(channel.id!!, page)
            MessagesPage(toResponses(list.take(size).reversed(), me), list.size > size)
        }
    }

    @Transactional(readOnly = true)
    fun pinned(username: String, channelId: UUID): List<ChatMessageResponse> {
        val (me, org) = chatMember(username)
        return toResponses(messageRepository.pinned(visibleChannel(me, org, channelId).id!!), me)
    }

    fun post(username: String, channelId: UUID, request: PostMessageRequest): ChatMessageResponse {
        val (me, org) = chatMember(username)
        val channel = postableChannel(me, org, channelId)
        val replyTo = request.replyToId?.let { id ->
            messageRepository.findById(id).filter { it.channel.id == channel.id }
                .orElseThrow { BadRequestException("The message you're replying to isn't in this conversation") }
        }
        val message = messageRepository.save(ChatMessage(channel = channel, author = me, body = request.body.trim(), replyTo = replyTo))
        markRead(me, channel, message.createdAt)
        afterPost(me, org, channel, message)
        return toResponses(listOf(message), me).first()
    }

    fun edit(username: String, messageId: UUID, request: EditMessageRequest): ChatMessageResponse {
        val (me, org) = chatMember(username)
        val message = visibleMessage(me, org, messageId)
        if (message.author?.id != me.id) throw ForbiddenException("You can only edit your own messages")
        if (message.isDeleted) throw BadRequestException("This message was deleted")
        if (pollRepository.findByMessageIdIn(listOf(messageId)).isNotEmpty()) throw BadRequestException("Polls can't be edited")
        message.body = request.body.trim()
        message.editedAt = LocalDateTime.now()
        message.touch()
        return toResponses(listOf(message), me).first()
    }

    /** Authors can delete their own messages; company admins can delete any. Kept as "message deleted". */
    fun deleteMessage(username: String, messageId: UUID) {
        val (me, org) = chatMember(username)
        val message = visibleMessage(me, org, messageId)
        if (message.author?.id != me.id && me.role != UserRole.ORG_ADMIN) {
            throw ForbiddenException("You can only delete your own messages")
        }
        if (message.isDeleted) return
        reactionRepository.deleteByMessageId(message.id!!)
        message.body = ""
        message.pinned = false
        message.deletedAt = LocalDateTime.now()
        message.touch()
    }

    /** Toggles one emoji reaction of the current person. */
    fun react(username: String, messageId: UUID, request: ReactRequest): ChatMessageResponse {
        val (me, org) = chatMember(username)
        val message = visibleMessage(me, org, messageId)
        if (message.isDeleted) throw BadRequestException("This message was deleted")
        val emoji = request.emoji.trim()
        reactionRepository.findByMessageIdAndUserIdAndEmoji(message.id!!, me.id!!, emoji).ifPresentOrElse(
            { reactionRepository.delete(it) },
            { reactionRepository.save(ChatReaction(message = message, user = me, emoji = emoji)) }
        )
        reactionRepository.flush()
        message.touch()
        return toResponses(listOf(message), me).first()
    }

    fun pin(username: String, messageId: UUID, request: PinRequest): ChatMessageResponse {
        val (me, org) = chatMember(username)
        val message = visibleMessage(me, org, messageId)
        if (!canPost(me, org, message.channel)) throw ForbiddenException("You can't pin messages here")
        if (message.isDeleted) throw BadRequestException("This message was deleted")
        message.pinned = request.pinned
        message.touch()
        return toResponses(listOf(message), me).first()
    }

    // ── polls ────────────────────────────────────────────────────────────────

    fun createPoll(username: String, channelId: UUID, request: CreatePollRequest): ChatMessageResponse {
        val (me, org) = chatMember(username)
        currentUser.requireFeature(org, Feature.POLLS)
        val channel = postableChannel(me, org, channelId)
        val options = request.options.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (options.size < 2) throw BadRequestException("A poll needs at least 2 different options")
        if (options.any { it.length > 200 }) throw BadRequestException("Options can be at most 200 characters")
        val question = request.question.trim()
        val message = messageRepository.save(ChatMessage(channel = channel, author = me, body = question))
        val poll = ChatPoll(message = message, question = question, multipleChoice = request.multipleChoice)
        options.forEachIndexed { i, text -> poll.options.add(PollOption(poll = poll, text = text, position = i)) }
        pollRepository.save(poll)
        pollRepository.flush()
        markRead(me, channel, message.createdAt)
        afterPost(me, org, channel, message, isPoll = true)
        return toResponses(listOf(message), me).first()
    }

    /** Replaces the person's votes with `optionIds` (empty = take my vote back). */
    fun vote(username: String, pollId: UUID, request: VoteRequest): ChatMessageResponse {
        val (me, org) = chatMember(username)
        val poll = pollRepository.findWithOptionsById(pollId).orElseThrow { NotFoundException("Poll not found") }
        val message = visibleMessage(me, org, poll.message.id!!)
        if (poll.closed) throw BadRequestException("This poll is closed")
        val chosen = request.optionIds.distinct()
        if (!poll.multipleChoice && chosen.size > 1) throw BadRequestException("Pick one option")
        val options = chosen.map { id -> poll.options.firstOrNull { it.id == id } ?: throw BadRequestException("Unknown option") }
        voteRepository.deleteAll(voteRepository.findByPollAndUser(poll.id!!, me.id!!))
        voteRepository.flush()
        voteRepository.saveAll(options.map { PollVote(option = it, user = me) })
        voteRepository.flush()
        message.touch()
        return toResponses(listOf(message), me).first()
    }

    fun closePoll(username: String, pollId: UUID): ChatMessageResponse {
        val (me, org) = chatMember(username)
        val poll = pollRepository.findWithOptionsById(pollId).orElseThrow { NotFoundException("Poll not found") }
        val message = visibleMessage(me, org, poll.message.id!!)
        if (message.author?.id != me.id && me.role != UserRole.ORG_ADMIN) throw ForbiddenException("Only the person who asked can close this poll")
        poll.closed = true
        message.touch()
        return toResponses(listOf(message), me).first()
    }

    fun markRead(username: String, channelId: UUID) {
        val (me, org) = chatMember(username)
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

    /** Before a person is removed: keep their messages (author cleared), drop their reactions, votes, read marks and memberships. */
    fun forgetUser(user: AppUser) {
        reactionRepository.deleteByUserId(user.id!!)
        voteRepository.deleteByUserId(user.id)
        messageRepository.clearAuthor(user.id)
        readRepository.deleteByUserId(user.id)
        channelRepository.clearCreator(user.id)
        channelRepository.findByOrganizationId(user.organization?.id ?: return).forEach { it.members.removeIf { m -> m.id == user.id } }
    }

    fun deleteAllFor(orgId: UUID) {
        voteRepository.deleteByOrganizationId(orgId)
        pollCleanup.deleteOptionsByOrganizationId(orgId)
        pollCleanup.deletePollsByOrganizationId(orgId)
        reactionRepository.deleteByOrganizationId(orgId)
        readRepository.deleteByOrganizationId(orgId)
        messageRepository.clearRepliesInOrg(orgId)
        messageRepository.deleteByOrganizationId(orgId)
        channelRepository.deleteAll(channelRepository.findByOrganizationId(orgId))
        channelRepository.flush()
    }

    // ── rules ────────────────────────────────────────────────────────────────

    private fun chatMember(username: String): Pair<AppUser, Organization> {
        val pair = currentUser.orgMember(username)
        currentUser.requireFeature(pair.second, Feature.CHAT)
        return pair
    }

    private fun canSee(me: AppUser, org: Organization, channel: ChatChannel): Boolean = when (channel.type) {
        ChannelType.GENERAL -> true
        ChannelType.ANNOUNCEMENT -> org.has(Feature.ANNOUNCEMENTS)
        ChannelType.TEAM -> org.has(Feature.TEAMS) && (me.role == UserRole.ORG_ADMIN || channel.team?.members?.any { it.id == me.id } == true)
        ChannelType.GROUP, ChannelType.DIRECT -> channel.members.any { it.id == me.id }
    }

    private fun canPost(me: AppUser, org: Organization, channel: ChatChannel): Boolean =
        canSee(me, org, channel) && (channel.type != ChannelType.ANNOUNCEMENT || me.role == UserRole.ORG_ADMIN)

    private fun canManage(me: AppUser, channel: ChatChannel): Boolean =
        channel.type == ChannelType.GROUP && (channel.createdBy?.id == me.id || me.role == UserRole.ORG_ADMIN)

    private fun visibleChannel(me: AppUser, org: Organization, channelId: UUID): ChatChannel =
        channelRepository.findWithMembersById(channelId)
            .filter { it.organization.id == org.id && canSee(me, org, it) }
            .orElseThrow { NotFoundException("Conversation not found") }

    private fun postableChannel(me: AppUser, org: Organization, channelId: UUID): ChatChannel {
        val channel = visibleChannel(me, org, channelId)
        if (!canPost(me, org, channel)) throw ForbiddenException("Only company admins can post announcements")
        return channel
    }

    private fun manageableGroup(me: AppUser, org: Organization, channelId: UUID): ChatChannel {
        val channel = visibleChannel(me, org, channelId)
        if (!canManage(me, channel)) throw ForbiddenException("Only the group's creator or a company admin can change it")
        return channel
    }

    private fun visibleMessage(me: AppUser, org: Organization, messageId: UUID): ChatMessage {
        val message = messageRepository.findWithChannelById(messageId)
            .filter { it.channel.organization.id == org.id }
            .orElseThrow { NotFoundException("Message not found") }
        visibleChannel(me, org, message.channel.id!!)
        return message
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun ensureSystemChannels(org: Organization) {
        ensureChannel(org, ChannelType.GENERAL, "general:${org.id}")
        if (org.has(Feature.ANNOUNCEMENTS)) ensureChannel(org, ChannelType.ANNOUNCEMENT, "announce:${org.id}")
        if (org.has(Feature.TEAMS)) teamRepository.findByOrganizationIdOrderByNameAsc(org.id!!).forEach { ensureTeamChannel(it) }
    }

    private fun ensureChannel(org: Organization, type: ChannelType, key: String) {
        if (channelRepository.findByChannelKey(key).isEmpty) channelRepository.save(ChatChannel(organization = org, type = type, channelKey = key))
    }

    private fun deleteChannel(channel: ChatChannel) {
        val id = channel.id!!
        voteRepository.deleteByChannelId(id)
        pollCleanup.deleteOptionsByChannelId(id)
        pollCleanup.deletePollsByChannelId(id)
        reactionRepository.deleteByChannelId(id)
        readRepository.deleteByChannelId(id)
        messageRepository.clearRepliesInChannel(id)
        messageRepository.deleteByChannelId(id)
        channelRepository.delete(channel)
    }

    private fun resolveMembers(org: Organization, ids: List<UUID>): Set<AppUser> {
        val unique = ids.distinct()
        if (unique.isEmpty()) return emptySet()
        val users = userRepository.findAllById(unique)
        if (users.size != unique.size || users.any { it.organization?.id != org.id }) throw NotFoundException("One or more employees were not found")
        return users.toSet()
    }

    private fun lastRead(me: AppUser, channel: ChatChannel): LocalDateTime? =
        readRepository.findByUserIdAndChannelId(me.id!!, channel.id!!).map { it.lastReadAt }.orElse(null)

    private fun markRead(me: AppUser, channel: ChatChannel, at: LocalDateTime) {
        val read = readRepository.findByUserIdAndChannelId(me.id!!, channel.id!!)
            .orElseGet { readRepository.save(ChatRead(user = me, channel = channel, lastReadAt = at)) }
        if (at.isAfter(read.lastReadAt)) read.lastReadAt = at
    }

    private fun link(channel: ChatChannel) = "/org?tab=chat&channel=${channel.id}"

    private fun titleFor(channel: ChatChannel) = when (channel.type) {
        ChannelType.GENERAL -> "#General"
        ChannelType.ANNOUNCEMENT -> "Announcements"
        ChannelType.TEAM -> "#${channel.team?.name ?: "team"}"
        ChannelType.GROUP -> channel.name ?: "a group"
        ChannelType.DIRECT -> "a direct message"
    }

    /** Announcements notify everyone; @username mentions notify that person if they can see the conversation. */
    private fun afterPost(me: AppUser, org: Organization, channel: ChatChannel, message: ChatMessage, isPoll: Boolean = false) {
        val colleagues = userRepository.findByOrganizationIdOrderByFullNameAsc(org.id!!).filter { it.id != me.id && it.active }
        if (channel.type == ChannelType.ANNOUNCEMENT) {
            notifications.notify(
                colleagues, NotificationType.ANNOUNCEMENT,
                if (isPoll) "📊 ${me.fullName} started a poll" else "📣 Announcement from ${me.fullName}",
                message.body, link(channel)
            )
            return
        }
        val tokens = mentionPattern.findAll(message.body).map { it.groupValues[1].lowercase() }.toSet()
        if (tokens.isEmpty()) return
        val mentioned = colleagues.filter { it.username.lowercase() in tokens && canSee(it, org, channel) }
        notifications.notify(mentioned, NotificationType.MENTION, "${me.fullName} mentioned you in ${titleFor(channel)}", message.body, link(channel))
    }

    private fun notifyAdded(me: AppUser, channel: ChatChannel, added: Collection<AppUser>) {
        notifications.notify(
            added.filter { it.id != me.id }, NotificationType.ADDED_TO_GROUP,
            "${me.fullName} added you to ${channel.name}", channel.description, link(channel)
        )
    }

    private fun toResponses(messages: List<ChatMessage>, me: AppUser): List<ChatMessageResponse> {
        if (messages.isEmpty()) return emptyList()
        val ids = messages.mapNotNull { it.id }
        val reactions = reactionRepository.findByMessageIdIn(ids).groupBy { it.message.id }
        val polls = pollRepository.findByMessageIdIn(ids).associateBy { it.message.id }
        val votes = if (polls.isEmpty()) emptyMap() else voteRepository.findByPollIds(polls.values.map { it.id!! }).groupBy { it.option.id }

        return messages.map { m ->
            val poll = polls[m.id]?.takeIf { !m.isDeleted }?.let { p ->
                val voters = p.options.flatMap { o -> votes[o.id].orEmpty().map { it.user.id } }.toSet()
                PollResponse(
                    id = p.id!!, question = p.question, multipleChoice = p.multipleChoice, closed = p.closed, totalVoters = voters.size,
                    options = p.options.map { o ->
                        val v = votes[o.id].orEmpty()
                        PollOptionResponse(o.id!!, o.text, v.size, v.map { it.user.fullName }, v.any { it.user.id == me.id })
                    }
                )
            }
            val reacts = if (m.isDeleted) emptyList() else reactions[m.id].orEmpty().groupBy { it.emoji }.map { (emoji, list) ->
                ReactionSummary(emoji, list.size, list.any { it.user.id == me.id }, list.map { it.user.fullName })
            }
            ChatMessageResponse(
                id = m.id!!,
                channelId = m.channel.id!!,
                authorId = m.author?.id,
                authorName = m.author?.fullName,
                body = if (m.isDeleted) "" else m.body,
                createdAt = m.createdAt,
                updatedAt = m.updatedAt ?: m.createdAt,
                editedAt = m.editedAt,
                deleted = m.isDeleted,
                pinned = m.isPinned,
                replyTo = m.replyTo?.let { r ->
                    ReplyPreview(r.id!!, r.author?.fullName, if (r.isDeleted) "" else r.body.take(160), r.isDeleted)
                },
                reactions = reacts,
                poll = poll
            )
        }
    }

    private fun ChatChannel.toResponse(me: AppUser, org: Organization, lastReadAt: LocalDateTime?): ChannelResponse {
        val other = if (type == ChannelType.DIRECT) members.firstOrNull { it.id != me.id } else null
        val people: List<AppUser> = when (type) {
            ChannelType.TEAM -> team?.members?.toList().orEmpty()
            ChannelType.GROUP, ChannelType.DIRECT -> members.toList()
            else -> emptyList()
        }
        val name = when (type) {
            ChannelType.GENERAL -> "General"
            ChannelType.ANNOUNCEMENT -> "Announcements"
            ChannelType.TEAM -> team?.name ?: "Team"
            ChannelType.GROUP -> this.name ?: "Group"
            ChannelType.DIRECT -> other?.fullName ?: "Former employee"
        }
        val memberCount = when (type) {
            ChannelType.GENERAL, ChannelType.ANNOUNCEMENT -> userRepository.countByOrganizationId(org.id!!).toInt()
            else -> people.size
        }
        val since = lastReadAt ?: me.createdAt
        return ChannelResponse(
            id = id!!,
            type = type,
            name = name,
            description = description ?: team?.description,
            teamId = team?.id,
            directUser = other?.let { UserSummary(it.id!!, it.fullName, it.username) },
            members = people.sortedBy { it.fullName.lowercase() }.map { UserSummary(it.id!!, it.fullName, it.username) },
            memberCount = memberCount,
            unread = messageRepository.countUnread(id, since, me.id!!),
            pinnedCount = messageRepository.countPinned(id),
            canPost = canPost(me, org, this),
            canManage = canManage(me, this),
            createdByName = createdBy?.fullName,
            lastMessage = toResponses(messageRepository.latest(id, PageRequest.of(0, 1)), me).firstOrNull()
        )
    }

    private fun String?.clean(): String? = this?.trim()?.ifBlank { null }
}
