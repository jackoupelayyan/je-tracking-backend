package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

enum class UserRole {
    /** Platform owner: manages companies. Belongs to no organization. */
    SUPER_ADMIN,
    /** Company administrator: manages employees, company settings and all orders. */
    ORG_ADMIN,
    /** Creates, edits and assigns orders, and posts updates. */
    DISPATCHER,
    /** Sees only the orders assigned to them, and posts updates on those. */
    DRIVER;

    val isOrgMember: Boolean get() = this != SUPER_ADMIN
    val canManageOrders: Boolean get() = this == ORG_ADMIN || this == DISPATCHER
    val canManageTeam: Boolean get() = this == ORG_ADMIN
}

/** A person who can sign in: the super admin, or an employee of one organization. */
@Entity
@Table(name = "app_users", indexes = [Index(name = "idx_users_org", columnList = "org_id")])
class AppUser(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @Column(nullable = false, unique = true)
    val username: String,

    @Column(nullable = false)
    var passwordHash: String,

    @Column(nullable = false)
    var fullName: String,

    @Column
    var email: String? = null,

    @Column
    var phone: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var role: UserRole,

    /** Null only for the super admin. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "org_id")
    val organization: Organization? = null,

    @Column(nullable = false)
    var active: Boolean = true,

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column
    var lastLoginAt: LocalDateTime? = null
) {
    override fun equals(other: Any?) = other is AppUser && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "AppUser(id=$id, username=$username)"
}
