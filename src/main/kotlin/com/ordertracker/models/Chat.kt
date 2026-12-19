package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Microsecond precision matches what PostgreSQL/H2 store, so "changed since X" polling never skips a row. */
fun nowMicros(): LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)

enum class ChannelType {
    /** Everyone in the company. */
    GENERAL,
    /** Everyone reads; only company admins post. */
    ANNOUNCEMENT,
    /** One team's members (company admins can join any). */
    TEAM,
    /** A named group of hand-picked people. */
    GROUP,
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

    /** Unique per channel ("general:<org>", "team:<team>", "dm:<org>:<a>:<b>", "group:<uuid>"), so it's never created twice. */
    @Column(nullable = false, unique = true)
    val channelKey: String,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    val team: Team? = null,

    /** GROUP only. */
    @Column
    var name: String? = null,

    @Column(length = 500)
    var description: String? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    var createdBy: AppUser? = null,

    /** The people in a DIRECT or GROUP channel; empty for the other types. */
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
    var body: String,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reply_to_id")
    var replyTo: ChatMessage? = null,

    @Column(nullable = false)
    val createdAt: LocalDateTime = nowMicros(),

    /** Bumped on every change (edit, reaction, vote, pin, delete) so clients can poll for changes. Null on old rows. */
    @Column
    var updatedAt: LocalDateTime? = createdAt,

    @Column
    var editedAt: LocalDateTime? = null,

    /** Soft delete keeps replies pointing somewhere. */
    @Column
    var deletedAt: LocalDateTime? = null,

    @Column
    var pinned: Boolean? = false
) {
    val isDeleted: Boolean get() = deletedAt != null
    val isPinned: Boolean get() = pinned == true
    fun touch() { updatedAt = nowMicros() }

    override fun equals(other: Any?) = other is ChatMessage && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
}

@Entity
@Table(
    name = "chat_reactions",
    uniqueConstraints = [UniqueConstraint(name = "uq_reaction", columnNames = ["message_id", "user_id", "emoji"])]
)
class ChatReaction(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "message_id", nullable = false)
    val message: ChatMessage,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: AppUser,

    @Column(nullable = false, length = 16)
    val emoji: String
)

@Entity
@Table(name = "chat_polls")
class ChatPoll(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "message_id", nullable = false, unique = true)
    val message: ChatMessage,

    @Column(nullable = false, length = 300)
    val question: String,

    @Column(nullable = false)
    val multipleChoice: Boolean = false,

    @Column(nullable = false)
    var closed: Boolean = false,

    @OneToMany(mappedBy = "poll", cascade = [CascadeType.ALL], orphanRemoval = true)
    @OrderBy("position ASC")
    val options: MutableList<PollOption> = mutableListOf()
)

@Entity
@Table(name = "chat_poll_options")
class PollOption(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "poll_id", nullable = false)
    val poll: ChatPoll,

    @Column(nullable = false, length = 200)
    val text: String,

    @Column(nullable = false)
    val position: Int,

    @OneToMany(mappedBy = "option", cascade = [CascadeType.ALL], orphanRemoval = true)
    val votes: MutableSet<PollVote> = mutableSetOf()
)

@Entity
@Table(
    name = "chat_poll_votes",
    uniqueConstraints = [UniqueConstraint(name = "uq_poll_vote", columnNames = ["option_id", "user_id"])]
)
class PollVote(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "option_id", nullable = false)
    val option: PollOption,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: AppUser
)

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
