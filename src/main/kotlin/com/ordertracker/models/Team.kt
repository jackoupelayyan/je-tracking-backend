package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

/** A group of employees inside one company, e.g. "North region" or "Night shift". People can be in several. */
@Entity
@Table(name = "teams", indexes = [Index(name = "idx_teams_org", columnList = "org_id")])
class Team(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "org_id", nullable = false)
    val organization: Organization,

    @Column(nullable = false)
    var name: String,

    @Column(length = 500)
    var description: String? = null,

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @ManyToMany
    @JoinTable(
        name = "team_members",
        joinColumns = [JoinColumn(name = "team_id")],
        inverseJoinColumns = [JoinColumn(name = "user_id")]
    )
    val members: MutableSet<AppUser> = mutableSetOf()
) {
    override fun equals(other: Any?) = other is Team && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "Team(id=$id, name=$name)"
}
