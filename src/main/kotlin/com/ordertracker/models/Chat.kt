package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

enum class ChannelType {
    /** Everyone in the company. */
    GENERAL,
    /** One team's members (company admins can join any). */
    TEAM,
    /** A private conversation between two employees. */
    DIRECT
}

@Entity
@Table(name = "chat_channels", indexes = [Index(name = "idx_channels_org", columnList = "org_id")])
class ChatChannel(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "org_id", nullable = false)
    val organization: Organization,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val type: ChannelType,

    /** Unique per channel ("general:<org>", "team:<team>", "dm:<org>:<a>:<b>"), so the same channel is never created twice. */
    @Column(nullable = false, unique = true)
    val channelKey: String,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    val team: Team? = null,

    /** The two people in a DIRECT channel; empty for the other types. */
    @ManyToMany
    @JoinTable(
        name = "chat_channel_members",
        joinColumns = [JoinColumn(name = "channel_id")],
        inverseJoinColumns = [JoinColumn(name = "user_id")]
    )
    val members: MutableSet<AppUser> = mutableSetOf(),

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now()
) {
    override fun equals(other: Any?) = other is ChatChannel && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "ChatChannel(id=$id, key=$channelKey)"
}

@Entity
@Table(name = "chat_messages", indexes = [Index(name = "idx_messages_channel_time", columnList = "channel_id, createdAt")])
class ChatMessage(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id", nullable = false)
    val channel: ChatChannel,

    /** Null once the author's account is removed; the message is kept. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    var author: AppUser? = null,

    @Column(nullable = false, columnDefinition = "TEXT")
    val body: String,

    // Microsecond precision matches what PostgreSQL/H2 store, so "messages after X" polling never skips one.
    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)
) {
    override fun equals(other: Any?) = other is ChatMessage && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
}

/** Up to when a person has read a channel, for unread counts. */
@Entity
@Table(
    name = "chat_reads",
    uniqueConstraints = [UniqueConstraint(name = "uq_chat_read", columnNames = ["user_id", "channel_id"])]
)
class ChatRead(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: AppUser,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id", nullable = false)
    val channel: ChatChannel,

    @Column(nullable = false)
    var lastReadAt: LocalDateTime = LocalDateTime.now()
)
