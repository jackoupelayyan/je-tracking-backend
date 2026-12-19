package com.ordertracker.repositories

import com.ordertracker.models.*
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

@Repository
interface ChatChannelRepository : JpaRepository<ChatChannel, UUID> {
    @EntityGraph(attributePaths = ["team", "team.members", "members", "createdBy"])
    fun findByOrganizationId(orgId: UUID): List<ChatChannel>

    @EntityGraph(attributePaths = ["team", "team.members", "members", "createdBy", "organization"])
    fun findWithMembersById(id: UUID): Optional<ChatChannel>

    fun findByChannelKey(key: String): Optional<ChatChannel>

    fun findByTeamId(teamId: UUID): List<ChatChannel>

    @Modifying
    @Query("update ChatChannel c set c.createdBy = null where c.createdBy.id = :userId")
    fun clearCreator(userId: UUID)
}

@Repository
interface ChatMessageRepository : JpaRepository<ChatMessage, UUID> {
    @EntityGraph(attributePaths = ["author", "replyTo", "replyTo.author"])
    @Query("select m from ChatMessage m where m.channel.id = :channelId order by m.createdAt desc")
    fun latest(channelId: UUID, page: Pageable): List<ChatMessage>

    @EntityGraph(attributePaths = ["author", "replyTo", "replyTo.author"])
    @Query("select m from ChatMessage m where m.channel.id = :channelId and m.createdAt < :before order by m.createdAt desc")
    fun before(channelId: UUID, before: LocalDateTime, page: Pageable): List<ChatMessage>

    /** New and changed messages, oldest change first. */
    @EntityGraph(attributePaths = ["author", "replyTo", "replyTo.author"])
    @Query(
        "select m from ChatMessage m where m.channel.id = :channelId " +
            "and coalesce(m.updatedAt, m.createdAt) > :since order by coalesce(m.updatedAt, m.createdAt) asc"
    )
    fun changedSince(channelId: UUID, since: LocalDateTime, page: Pageable): List<ChatMessage>

    @EntityGraph(attributePaths = ["author", "replyTo", "replyTo.author"])
    @Query("select m from ChatMessage m where m.channel.id = :channelId and m.pinned = true and m.deletedAt is null order by m.createdAt desc")
    fun pinned(channelId: UUID): List<ChatMessage>

    @Query(
        "select count(m) from ChatMessage m where m.channel.id = :channelId and m.createdAt > :since " +
            "and m.deletedAt is null and (m.author is null or m.author.id <> :me)"
    )
    fun countUnread(channelId: UUID, since: LocalDateTime, me: UUID): Long

    @Query("select count(m) from ChatMessage m where m.channel.id = :channelId and m.pinned = true and m.deletedAt is null")
    fun countPinned(channelId: UUID): Long

    @EntityGraph(attributePaths = ["author", "channel", "channel.organization"])
    fun findWithChannelById(id: UUID): Optional<ChatMessage>

    @Modifying
    @Query("update ChatMessage m set m.replyTo = null where m.channel.id = :channelId")
    fun clearRepliesInChannel(channelId: UUID)

    @Modifying
    @Query("update ChatMessage m set m.replyTo = null where m.channel.id in (select c.id from ChatChannel c where c.organization.id = :orgId)")
    fun clearRepliesInOrg(orgId: UUID)

    @Modifying
    @Query("delete from ChatMessage m where m.channel.id = :channelId")
    fun deleteByChannelId(channelId: UUID)

    @Modifying
    @Query("delete from ChatMessage m where m.channel.id in (select c.id from ChatChannel c where c.organization.id = :orgId)")
    fun deleteByOrganizationId(orgId: UUID)

    @Modifying
    @Query("update ChatMessage m set m.author = null where m.author.id = :userId")
    fun clearAuthor(userId: UUID)
}

@Repository
interface ChatReactionRepository : JpaRepository<ChatReaction, UUID> {
    @EntityGraph(attributePaths = ["user"])
    fun findByMessageIdIn(ids: Collection<UUID>): List<ChatReaction>

    fun findByMessageIdAndUserIdAndEmoji(messageId: UUID, userId: UUID, emoji: String): Optional<ChatReaction>

    @Modifying
    @Query("delete from ChatReaction r where r.message.id = :messageId")
    fun deleteByMessageId(messageId: UUID)

    @Modifying
    @Query("delete from ChatReaction r where r.message.id in (select m.id from ChatMessage m where m.channel.id = :channelId)")
    fun deleteByChannelId(channelId: UUID)

    @Modifying
    @Query("delete from ChatReaction r where r.message.id in (select m.id from ChatMessage m where m.channel.id in (select c.id from ChatChannel c where c.organization.id = :orgId))")
    fun deleteByOrganizationId(orgId: UUID)

    @Modifying
    @Query("delete from ChatReaction r where r.user.id = :userId")
    fun deleteByUserId(userId: UUID)
}

@Repository
interface ChatPollRepository : JpaRepository<ChatPoll, UUID> {
    @EntityGraph(attributePaths = ["options", "message"])
    fun findByMessageIdIn(ids: Collection<UUID>): List<ChatPoll>

    @EntityGraph(attributePaths = ["options", "message", "message.channel"])
    fun findWithOptionsById(id: UUID): Optional<ChatPoll>
}

@Repository
interface PollVoteRepository : JpaRepository<PollVote, UUID> {
    @EntityGraph(attributePaths = ["user", "option"])
    @Query("select v from PollVote v where v.option.poll.id in :pollIds")
    fun findByPollIds(pollIds: Collection<UUID>): List<PollVote>

    @Query("select v from PollVote v where v.option.poll.id = :pollId and v.user.id = :userId")
    fun findByPollAndUser(pollId: UUID, userId: UUID): List<PollVote>

    @Modifying
    @Query("delete from PollVote v where v.user.id = :userId")
    fun deleteByUserId(userId: UUID)

    @Modifying
    @Query("delete from PollVote v where v.option.id in (select o.id from PollOption o where o.poll.message.channel.id = :channelId)")
    fun deleteByChannelId(channelId: UUID)

    @Modifying
    @Query("delete from PollVote v where v.option.id in (select o.id from PollOption o where o.poll.message.channel.organization.id = :orgId)")
    fun deleteByOrganizationId(orgId: UUID)
}

@Repository
interface PollCleanupRepository : JpaRepository<PollOption, UUID> {
    @Modifying
    @Query("delete from PollOption o where o.poll.id in (select p.id from ChatPoll p where p.message.channel.id = :channelId)")
    fun deleteOptionsByChannelId(channelId: UUID)

    @Modifying
    @Query("delete from ChatPoll p where p.message.id in (select m.id from ChatMessage m where m.channel.id = :channelId)")
    fun deletePollsByChannelId(channelId: UUID)

    @Modifying
    @Query("delete from PollOption o where o.poll.id in (select p.id from ChatPoll p where p.message.channel.organization.id = :orgId)")
    fun deleteOptionsByOrganizationId(orgId: UUID)

    @Modifying
    @Query("delete from ChatPoll p where p.message.id in (select m.id from ChatMessage m where m.channel.organization.id = :orgId)")
    fun deletePollsByOrganizationId(orgId: UUID)
}

@Repository
interface ChatReadRepository : JpaRepository<ChatRead, UUID> {
    fun findByUserIdAndChannelId(userId: UUID, channelId: UUID): Optional<ChatRead>

    fun findByUserId(userId: UUID): List<ChatRead>

    @Modifying
    @Query("delete from ChatRead r where r.user.id = :userId")
    fun deleteByUserId(userId: UUID)

    @Modifying
    @Query("delete from ChatRead r where r.channel.id = :channelId")
    fun deleteByChannelId(channelId: UUID)

    @Modifying
    @Query("delete from ChatRead r where r.channel.id in (select c.id from ChatChannel c where c.organization.id = :orgId)")
    fun deleteByOrganizationId(orgId: UUID)
}

@Repository
interface NotificationRepository : JpaRepository<Notification, UUID> {
    @Query("select n from Notification n where n.user.id = :userId order by n.createdAt desc")
    fun latestFor(userId: UUID, page: Pageable): List<Notification>

    fun countByUserIdAndReadAtIsNull(userId: UUID): Long

    @Modifying
    @Query("update Notification n set n.readAt = :at where n.user.id = :userId and n.readAt is null")
    fun markAllRead(userId: UUID, at: LocalDateTime)

    @Modifying
    @Query("delete from Notification n where n.user.id = :userId")
    fun deleteByUserId(userId: UUID)

    @Modifying
    @Query("delete from Notification n where n.user.id in (select u.id from AppUser u where u.organization.id = :orgId)")
    fun deleteByOrganizationId(orgId: UUID)
}
