package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

@Entity
@Table(
    name = "order_updates",
    indexes = [Index(name = "idx_order_updates_order", columnList = "order_id")]
)
class OrderUpdate(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    val order: Order,

    @Column(nullable = false, columnDefinition = "TEXT")
    val message: String,

    @Column
    val location: String? = null,

    /** The order's status at the moment this update was posted (null for legacy rows). */
    @Enumerated(EnumType.STRING)
    @Column
    val status: OrderStatus? = null,

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now()
) {
    override fun equals(other: Any?) = other is OrderUpdate && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "OrderUpdate(id=$id)"
}
