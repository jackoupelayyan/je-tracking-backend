package com.ordertracker.models

import jakarta.persistence.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

enum class OrderStatus {
    PENDING,
    IN_TRANSIT,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED;

    val isTerminal: Boolean get() = this == DELIVERED || this == CANCELLED

    val label: String
        get() = when (this) {
            PENDING -> "Order Received"
            IN_TRANSIT -> "In Transit"
            OUT_FOR_DELIVERY -> "Out for Delivery"
            DELIVERED -> "Delivered"
            CANCELLED -> "Cancelled"
        }
}

@Entity
@Table(
    name = "orders",
    indexes = [Index(name = "idx_orders_org", columnList = "org_id")]
)
class Order(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,

    @Column(nullable = false, unique = true)
    val trackingNumber: String,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "org_id", nullable = false)
    val organization: Organization,

    @Column(nullable = false)
    var customerName: String,

    @Column
    var customerPhone: String? = null,

    @Column
    var customerEmail: String? = null,

    @Column(nullable = false)
    var origin: String,

    @Column(nullable = false)
    var destination: String,

    @Column(columnDefinition = "TEXT")
    var description: String? = null,

    @Column
    var estimatedDelivery: LocalDate? = null,

    /** The employee (usually a driver) responsible for this parcel. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_to_id")
    var assignedTo: AppUser? = null,

    /** The team responsible, if any (e.g. a region or shift). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    var team: Team? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    var createdBy: AppUser? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: OrderStatus = OrderStatus.PENDING,

    @Column(nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    // Nullable so existing rows survive `ddl-auto: update` on an existing database.
    @Column
    var updatedAt: LocalDateTime? = LocalDateTime.now(),

    @OneToMany(mappedBy = "order", cascade = [CascadeType.ALL], fetch = FetchType.LAZY, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    val updates: MutableList<OrderUpdate> = mutableListOf()
) {
    fun touch() {
        updatedAt = LocalDateTime.now()
    }

    override fun equals(other: Any?) = other is Order && id != null && id == other.id
    override fun hashCode() = javaClass.hashCode()
    override fun toString() = "Order(id=$id, trackingNumber=$trackingNumber)"
}
