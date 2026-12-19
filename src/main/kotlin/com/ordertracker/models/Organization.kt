package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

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

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now()
) {
    override fun equals(other: Any?) = other is Organization && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "Organization(id=$id, name=$name)"
}
