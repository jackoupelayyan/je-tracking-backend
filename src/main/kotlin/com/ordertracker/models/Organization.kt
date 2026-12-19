package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

/** Parts of the app the super admin can switch on or off per company. */
enum class Feature {
    CHAT, ANNOUNCEMENTS, POLLS, TEAMS, INTERNAL_NOTES, ANALYTICS, EXPORT
}

/** A company. Its people are [AppUser]s; its parcels are [Order]s. */
@Entity
@Table(name = "organizations")
class Organization(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @Column(nullable = false)
    var name: String,

    @Column
    var contactEmail: String? = null,

    @Column
    var phone: String? = null,

    @Column
    var address: String? = null,

    /** Suspended companies can't sign in. Null on rows from before this column = active. */
    @Column
    var active: Boolean? = true,

    /** Null = unlimited. */
    @Column
    var maxEmployees: Int? = null,

    /** Everything not listed here is on, so new features are on by default for existing companies. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "org_disabled_features", joinColumns = [JoinColumn(name = "org_id")])
    @Enumerated(EnumType.STRING)
    @Column(name = "feature")
    val disabledFeatures: MutableSet<Feature> = mutableSetOf(),

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now()
) {
    val isActive: Boolean get() = active != false
    fun has(feature: Feature) = feature !in disabledFeatures
    val enabledFeatures: List<Feature> get() = Feature.entries.filter { has(it) }

    override fun equals(other: Any?) = other is Organization && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "Organization(id=$id, name=$name)"
}
