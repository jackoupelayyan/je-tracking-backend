package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

enum class NotificationType { ORDER_ASSIGNED, MENTION, ANNOUNCEMENT, ADDED_TO_GROUP }

/** Something a person should notice. `link` is a path in the web app. */
@Entity
@Table(name = "notifications", indexes = [Index(name = "idx_notifications_user_time", columnList = "user_id, createdAt")])
class Notification(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: AppUser,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val type: NotificationType,

    @Column(nullable = false, length = 200)
    val title: String,

    @Column(length = 300)
    val body: String? = null,

    @Column(length = 300)
    val link: String? = null,

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column
    var readAt: LocalDateTime? = null
)
