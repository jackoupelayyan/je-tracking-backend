package com.ordertracker.repositories

import com.ordertracker.models.ChatChannel
import com.ordertracker.models.ChatMessage
import com.ordertracker.models.ChatRead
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
    @EntityGraph(attributePaths = ["team", "team.members", "members"])
    fun findByOrganizationId(orgId: UUID): List<ChatChannel>

    @EntityGraph(attributePaths = ["team", "team.members", "members"])
    fun findWithMembersById(id: UUID): Optional<ChatChannel>

    fun findByChannelKey(key: String): Optional<ChatChannel>

    fun findByTeamId(teamId: UUID): List<ChatChannel>
}

@Repository
interface ChatMessageRepository : JpaRepository<ChatMessage, UUID> {
    @EntityGraph(attributePaths = ["author"])
    @Query("select m from ChatMessage m where m.channel.id = :channelId order by m.createdAt desc")
    fun latest(channelId: UUID, page: Pageable): List<ChatMessage>

    @EntityGraph(attributePaths = ["author"])
    @Query("select m from ChatMessage m where m.channel.id = :channelId and m.createdAt < :before order by m.createdAt desc")
    fun before(channelId: UUID, before: LocalDateTime, page: Pageable): List<ChatMessage>

    @EntityGraph(attributePaths = ["author"])
    @Query("select m from ChatMessage m where m.channel.id = :channelId and m.createdAt > :after order by m.createdAt asc")
    fun after(channelId: UUID, after: LocalDateTime, page: Pageable): List<ChatMessage>

    @Query(
        "select count(m) from ChatMessage m where m.channel.id = :channelId and m.createdAt > :since " +
            "and (m.author is null or m.author.id <> :me)"
    )
    fun countUnread(channelId: UUID, since: LocalDateTime, me: UUID): Long

    @EntityGraph(attributePaths = ["author", "channel"])
    fun findWithChannelById(id: UUID): Optional<ChatMessage>

    @Modifying
    @Query("delete from ChatMessage m where m.channel.id = :channelId")
    fun deleteByChannelId(channelId: UUID)

    @Modifying
    @Query("delete from ChatMessage m where m.channel.organization.id = :orgId")
    fun deleteByOrganizationId(orgId: UUID)

    @Modifying
    @Query("update ChatMessage m set m.author = null where m.author.id = :userId")
    fun clearAuthor(userId: UUID)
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
    @Query("delete from ChatRead r where r.channel.organization.id = :orgId")
    fun deleteByOrganizationId(orgId: UUID)
}
