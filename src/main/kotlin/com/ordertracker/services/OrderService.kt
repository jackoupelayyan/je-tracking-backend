package com.ordertracker.services

import com.ordertracker.dto.*
import com.ordertracker.exceptions.BadRequestException
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.*
import com.ordertracker.repositories.*
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.time.LocalDateTime
import java.util.UUID

/**
 * Orders seen by company employees:
 * - ORG_ADMIN and DISPATCHER see and manage every order of their company.
 * - DRIVER sees only orders assigned to them and can only post updates on those.
 */
@Service
@Transactional
class OrderService(
    private val orderRepository: OrderRepository,
    private val orgRepository: OrganizationRepository,
    private val userRepository: UserRepository,
    private val updateRepository: OrderUpdateRepository,
    private val currentUser: CurrentUser,
    private val employeeService: EmployeeService,
    private val teamRepository: TeamRepository,
    private val notifications: NotificationService
) {
    private val random = SecureRandom()

    fun createOrder(username: String, request: CreateOrderRequest): OrderResponse {
        val (me, org) = currentUser.orderManager(username)
        val assignee = request.assignedToId?.let { assignable(org, it) }
        val team = request.teamId?.let { teamOf(org, it) }
        val order = Order(
            trackingNumber = generateUniqueTrackingNumber(),
            organization = org,
            customerName = request.customerName.trim(),
            customerPhone = request.customerPhone.clean(),
            customerEmail = request.customerEmail.clean(),
            origin = request.origin.trim(),
            destination = request.destination.trim(),
            description = request.description.clean(),
            estimatedDelivery = request.estimatedDelivery,
            assignedTo = assignee,
            team = team,
            createdBy = me
        )
        order.updates.add(
            OrderUpdate(order = order, message = "Order created", location = order.origin, status = OrderStatus.PENDING, author = me)
        )
        team?.let { order.updates.add(note(order, me, "Team: ${it.name}")) }
        assignee?.let { order.updates.add(note(order, me, "Assigned to ${it.fullName}")) }
        val saved = orderRepository.save(order)
        assignee?.let { notifyAssigned(me, it, saved) }
        return saved.toResponse()
    }

    /**
     * @param assignee "me", "unassigned", or an employee id. Ignored for drivers, who always see only their own.
     */
    @Transactional(readOnly = true)
    fun getOrdersForUser(username: String, status: OrderStatus?, query: String?, assignee: String?, teamId: UUID? = null): List<OrderResponse> {
        val (me, org) = currentUser.orgMember(username)
        return visibleOrders(me, org)
            .filterAssignee(if (me.role == UserRole.DRIVER) null else assignee, me)
            .filter { teamId == null || it.team?.id == teamId }
            .filter(status, query)
            .map { it.toResponse() }
    }

    @Transactional(readOnly = true)
    fun getOrderForUser(orderId: UUID, username: String): OrderResponse {
        val (me, org) = currentUser.orgMember(username)
        return findVisibleOrder(orderId, me, org).toResponse()
    }

    @Transactional(readOnly = true)
    fun getPublicOrder(trackingNumber: String): PublicOrderResponse {
        val order = orderRepository.findByTrackingNumber(trackingNumber.trim().uppercase())
            .orElseThrow { NotFoundException("No order found with tracking number $trackingNumber") }
        return order.toPublicResponse()
    }

    @Transactional(readOnly = true)
    fun getAllOrders(status: OrderStatus?, query: String?): List<OrderResponse> =
        orderRepository.findAllByOrderByCreatedAtDesc().filter(status, query).map { it.toResponse() }

    fun updateOrder(orderId: UUID, username: String, request: UpdateOrderRequest): OrderResponse {
        val (me, org) = currentUser.orderManager(username)
        val order = findVisibleOrder(orderId, me, org)
        order.customerName = request.customerName.trim()
        order.customerPhone = request.customerPhone.clean()
        order.customerEmail = request.customerEmail.clean()
        order.origin = request.origin.trim()
        order.destination = request.destination.trim()
        order.description = request.description.clean()
        order.estimatedDelivery = request.estimatedDelivery
        val team = request.teamId?.let { teamOf(org, it) }
        if (order.team?.id != team?.id) {
            order.team = team
            order.updates.add(note(order, me, team?.let { "Team: ${it.name}" } ?: "Removed from team"))
        }
        changeAssignee(order, me, request.assignedToId?.let { assignable(org, it) })
        order.touch()
        return orderRepository.saveAndFlush(order).toResponse()
    }

    fun assign(orderId: UUID, username: String, request: AssignRequest): OrderResponse {
        val (me, org) = currentUser.orderManager(username)
        val order = findVisibleOrder(orderId, me, org)
        changeAssignee(order, me, request.userId?.let { assignable(org, it) })
        order.touch()
        return orderRepository.saveAndFlush(order).toResponse()
    }

    fun deleteOrder(orderId: UUID, username: String) {
        val (me, org) = currentUser.orderManager(username)
        orderRepository.delete(findVisibleOrder(orderId, me, org))
    }

    fun addUpdate(orderId: UUID, username: String, request: OrderUpdateRequest): OrderResponse {
        val (me, org) = currentUser.orgMember(username)
        val order = findVisibleOrder(orderId, me, org)
        if (request.internalNote) currentUser.requireFeature(org, Feature.INTERNAL_NOTES)
        if (request.internalNote && request.status != null) {
            throw BadRequestException("A status change is always public; post it without the internal-note option")
        }
        request.status?.let { order.status = it }
        order.updates.add(
            OrderUpdate(
                order = order,
                message = request.message.trim(),
                location = request.location.clean(),
                status = order.status,
                author = me,
                internalNote = request.internalNote
            )
        )
        order.touch()
        return orderRepository.saveAndFlush(order).toResponse()
    }

    fun updateStatus(orderId: UUID, username: String, request: UpdateStatusRequest): OrderResponse {
        val (me, org) = currentUser.orgMember(username)
        val order = findVisibleOrder(orderId, me, org)
        if (order.status == request.status && request.message.isNullOrBlank()) {
            throw BadRequestException("Order is already ${request.status.label}")
        }
        order.status = request.status
        order.updates.add(
            OrderUpdate(
                order = order,
                message = request.message.clean() ?: "Status changed to ${request.status.label}",
                location = request.location.clean(),
                status = request.status,
                author = me
            )
        )
        order.touch()
        return orderRepository.saveAndFlush(order).toResponse()
    }

    @Transactional(readOnly = true)
    fun orgStats(username: String): OrgStatsResponse {
        val (me, org) = currentUser.orgMember(username)
        val orders = visibleOrders(me, org)
        val weekAgo = LocalDateTime.now().minusDays(7)
        val byStatus = OrderStatus.entries.associateWith { s -> orders.count { it.status == s }.toLong() }
        return OrgStatsResponse(
            total = orders.size.toLong(),
            byStatus = byStatus,
            createdLast7Days = orders.count { it.createdAt.isAfter(weekAgo) }.toLong(),
            deliveredLast7Days = orders.count {
                it.status == OrderStatus.DELIVERED && (it.updatedAt ?: it.createdAt).isAfter(weekAgo)
            }.toLong(),
            unassignedActive = orders.count { !it.status.isTerminal && it.assignedTo == null }.toLong()
        )
    }

    /** Latest timeline entries across the company (drivers: only their own orders). */
    @Transactional(readOnly = true)
    fun activity(username: String, limit: Int): List<ActivityResponse> {
        val (me, org) = currentUser.orgMember(username)
        val size = limit.coerceIn(1, 200)
        // Drivers: over-fetch then keep their orders. Fine at this scale; a query would be better for huge fleets.
        val page = PageRequest.of(0, if (me.role == UserRole.DRIVER) size * 5 else size)
        return updateRepository.findRecentForOrg(org.id!!, page)
            .filter { me.role != UserRole.DRIVER || it.order.assignedTo?.id == me.id }
            .take(size)
            .map {
                ActivityResponse(
                    id = it.id!!, message = it.message, location = it.location, status = it.status,
                    internalNote = it.isInternal, authorName = it.author?.fullName, createdAt = it.createdAt,
                    orderId = it.order.id!!, trackingNumber = it.order.trackingNumber, customerName = it.order.customerName
                )
            }
    }

    @Transactional(readOnly = true)
    fun adminStats(): AdminStatsResponse {
        val found = orderRepository.countByStatus().associate { it.status to it.count }
        val byStatus = OrderStatus.entries.associateWith { found[it] ?: 0L }
        return AdminStatsResponse(
            totalOrganizations = orgRepository.count(),
            totalUsers = userRepository.countByRoleNot(UserRole.SUPER_ADMIN),
            totalOrders = byStatus.values.sum(),
            byStatus = byStatus,
            createdLast7Days = orderRepository.countByCreatedAtAfter(LocalDateTime.now().minusDays(7))
        )
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun visibleOrders(me: AppUser, org: Organization): List<Order> {
        val all = orderRepository.findByOrganizationIdOrderByCreatedAtDesc(org.id!!)
        return if (me.role == UserRole.DRIVER) all.filter { it.assignedTo?.id == me.id } else all
    }

    /** Orders another company owns, or a driver isn't assigned to, answer 404 so ids can't be probed. */
    private fun findVisibleOrder(orderId: UUID, me: AppUser, org: Organization): Order =
        orderRepository.findWithDetailsById(orderId)
            .filter { it.organization.id == org.id }
            .filter { me.role != UserRole.DRIVER || it.assignedTo?.id == me.id }
            .orElseThrow { NotFoundException("Order not found") }

    private fun teamOf(org: Organization, teamId: UUID): Team {
        currentUser.requireFeature(org, Feature.TEAMS)
        return teamRepository.findById(teamId).filter { it.organization.id == org.id }
            .orElseThrow { NotFoundException("Team not found") }
    }

    private fun assignable(org: Organization, userId: UUID): AppUser {
        val user = employeeService.findMember(org, userId)
        if (!user.active) throw BadRequestException("${user.fullName}'s account is deactivated")
        return user
    }

    /** Assignment changes are logged as internal notes, so customers never see employee names. */
    private fun changeAssignee(order: Order, me: AppUser, assignee: AppUser?) {
        if (order.assignedTo?.id == assignee?.id) return
        order.assignedTo = assignee
        order.updates.add(note(order, me, assignee?.let { "Assigned to ${it.fullName}" } ?: "Unassigned"))
        assignee?.let { notifyAssigned(me, it, order) }
    }

    private fun notifyAssigned(me: AppUser, assignee: AppUser, order: Order) {
        if (assignee.id == me.id) return
        notifications.notify(
            listOf(assignee), NotificationType.ORDER_ASSIGNED, "${me.fullName} assigned you ${order.trackingNumber}",
            "${order.customerName} · ${order.origin} → ${order.destination}", "/org?tab=orders"
        )
    }

    /** Dashboard numbers over the last [days] days. Drivers get figures for their own orders. */
    @Transactional(readOnly = true)
    fun analytics(username: String, days: Int): AnalyticsResponse {
        val (me, org) = currentUser.orgMember(username)
        currentUser.requireFeature(org, Feature.ANALYTICS)
        val span = days.coerceIn(7, 90)
        val orders = visibleOrders(me, org)
        val today = java.time.LocalDate.now()
        val from = today.minusDays(span - 1L)
        fun deliveredAt(o: Order) = if (o.status != OrderStatus.DELIVERED) null
            else (o.updates.filter { it.status == OrderStatus.DELIVERED && !it.isInternal }.minOfOrNull { it.createdAt } ?: o.updatedAt ?: o.createdAt)

        val delivered = orders.mapNotNull { o -> deliveredAt(o)?.let { o to it } }
        val inPeriod = delivered.filter { !it.second.toLocalDate().isBefore(from) }
        val dayStats = (0 until span).map { i ->
            val d = from.plusDays(i.toLong())
            DayStat(d, orders.count { it.createdAt.toLocalDate() == d }, delivered.count { it.second.toLocalDate() == d })
        }
        val avgHours = inPeriod.map { (o, at) -> java.time.Duration.between(o.createdAt, at).toMinutes() / 60.0 }
            .takeIf { it.isNotEmpty() }?.average()
        val withEta = inPeriod.filter { it.first.estimatedDelivery != null }
        val onTime = withEta.takeIf { it.isNotEmpty() }?.let { list ->
            list.count { (o, at) -> !at.toLocalDate().isAfter(o.estimatedDelivery) }.toDouble() / list.size
        }
        val people = orders.mapNotNull { it.assignedTo }.distinctBy { it.id }.map { u ->
            val mine = orders.filter { it.assignedTo?.id == u.id }
            PersonStat(u.id!!, u.fullName, inPeriod.count { it.first.assignedTo?.id == u.id }, mine.count { !it.status.isTerminal })
        }.sortedWith(compareByDescending<PersonStat> { it.delivered }.thenByDescending { it.active }).take(8)
        val teams = if (!org.has(Feature.TEAMS)) emptyList() else orders.mapNotNull { it.team }.distinctBy { it.id }.map { t ->
            TeamStat(t.id!!, t.name, inPeriod.count { it.first.team?.id == t.id }, orders.count { it.team?.id == t.id && !it.status.isTerminal })
        }.sortedByDescending { it.delivered + it.active }

        return AnalyticsResponse(
            days = dayStats,
            byStatus = OrderStatus.entries.associateWith { s -> orders.count { it.status == s }.toLong() },
            avgDeliveryHours = avgHours,
            onTimeRate = onTime,
            topDrivers = people,
            teams = teams
        )
    }

    private fun note(order: Order, me: AppUser, message: String) =
        OrderUpdate(order = order, message = message, status = order.status, author = me, internalNote = true)

    private fun List<Order>.filterAssignee(assignee: String?, me: AppUser): List<Order> = when {
        assignee.isNullOrBlank() -> this
        assignee == "me" -> filter { it.assignedTo?.id == me.id }
        assignee == "unassigned" -> filter { it.assignedTo == null }
        else -> {
            val id = runCatching { UUID.fromString(assignee) }.getOrNull()
                ?: throw BadRequestException("assignee must be 'me', 'unassigned' or an employee id")
            filter { it.assignedTo?.id == id }
        }
    }

    private fun List<Order>.filter(status: OrderStatus?, query: String?): List<Order> {
        val q = query?.trim()?.lowercase()?.ifBlank { null }
        return filter { o ->
            (status == null || o.status == status) &&
                (q == null || listOfNotNull(
                    o.trackingNumber, o.customerName, o.customerPhone, o.customerEmail,
                    o.origin, o.destination, o.organization.name, o.assignedTo?.fullName, o.team?.name
                ).any { it.lowercase().contains(q) })
        }
    }

    private fun String?.clean(): String? = this?.trim()?.ifBlank { null }

    private fun generateUniqueTrackingNumber(): String {
        // No 0/O/1/I so codes are easy to read out over the phone.
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        var tracking: String
        do {
            tracking = "TRK-" + (1..8).map { chars[random.nextInt(chars.length)] }.joinToString("")
        } while (orderRepository.existsByTrackingNumber(tracking))
        return tracking
    }

    private fun AppUser.summary() = UserSummary(id!!, fullName, username)

    private fun OrderUpdate.toResponse() =
        OrderUpdateResponse(id!!, message, location, status, isInternal, author?.fullName, createdAt)

    private fun Order.toResponse() = OrderResponse(
        id = id!!,
        trackingNumber = trackingNumber,
        organizationName = organization.name,
        customerName = customerName,
        customerPhone = customerPhone,
        customerEmail = customerEmail,
        origin = origin,
        destination = destination,
        description = description,
        estimatedDelivery = estimatedDelivery,
        status = status,
        assignedTo = assignedTo?.summary(),
        team = team?.let { TeamSummary(it.id!!, it.name) },
        createdByName = createdBy?.fullName,
        createdAt = createdAt,
        updatedAt = updatedAt ?: createdAt,
        updates = updates.sortedBy { it.createdAt }.map { it.toResponse() }
    )

    private fun Order.toPublicResponse() = PublicOrderResponse(
        trackingNumber = trackingNumber,
        organizationName = organization.name,
        customerName = maskName(customerName),
        origin = origin,
        destination = destination,
        description = description,
        estimatedDelivery = estimatedDelivery,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt ?: createdAt,
        updates = updates.filter { !it.isInternal }.sortedBy { it.createdAt }
            .map { PublicUpdateResponse(it.id!!, it.message, it.location, it.status, it.createdAt) }
    )

    /** "John Michael Doe" -> "John D." */
    private fun maskName(name: String): String {
        val parts = name.trim().split(Regex("\\s+"))
        return if (parts.size < 2) parts.first() else "${parts.first()} ${parts.last().first().uppercaseChar()}."
    }
}
