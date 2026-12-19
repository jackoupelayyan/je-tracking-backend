package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

enum class UserRole {
    SUPER_ADMIN, ORG
}

// Plain class (not `data class`): JPA entities with bidirectional relations must not
// generate equals/hashCode/toString over their associations (infinite recursion / lazy loads).
@Entity
@Table(name = "organizations")
class Organization(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @Column(nullable = false, unique = true)
    val username: String,

    @Column(nullable = false)
    var passwordHash: String,

    @Column(nullable = false)
    var name: String,

    @Column
    var contactEmail: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val role: UserRole = UserRole.ORG,

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @OneToMany(mappedBy = "organization", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    val orders: MutableList<Order> = mutableListOf()
) {
    override fun equals(other: Any?) = other is Organization && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "Organization(id=$id, username=$username)"
}
