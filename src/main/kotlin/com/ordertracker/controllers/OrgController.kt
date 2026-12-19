package com.ordertracker.controllers

import com.ordertracker.dto.*
import com.ordertracker.models.OrderStatus
import com.ordertracker.services.OrderService
import com.ordertracker.services.ChatService
import com.ordertracker.services.EmployeeService
import com.ordertracker.services.TeamService
import org.springframework.format.annotation.DateTimeFormat
import java.time.LocalDateTime
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

/** Everything a company employee does. Per-role rules are enforced in the services. */
@RestController
@RequestMapping("/api/org")
class OrgController(
    private val orderService: OrderService,
    private val employeeService: EmployeeService,
    private val teamService: TeamService,
    private val chatService: ChatService
) {
    // ── Orders ───────────────────────────────────────────────────────────────

    @GetMapping("/stats")
    fun stats(@AuthenticationPrincipal username: String): OrgStatsResponse = orderService.orgStats(username)

    @GetMapping("/activity")
    fun activity(@AuthenticationPrincipal username: String, @RequestParam(defaultValue = "50") limit: Int): List<ActivityResponse> =
        orderService.activity(username, limit)

    @GetMapping("/orders")
    fun getOrders(
        @AuthenticationPrincipal username: String,
        @RequestParam(required = false) status: OrderStatus?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) assignee: String?,
        @RequestParam(required = false) team: UUID?
    ): List<OrderResponse> = orderService.getOrdersForUser(username, status, q, assignee, team)

    @PostMapping("/orders")
    fun createOrder(@AuthenticationPrincipal username: String, @Valid @RequestBody request: CreateOrderRequest): ResponseEntity<OrderResponse> =
        ResponseEntity.status(201).body(orderService.createOrder(username, request))

    @GetMapping("/orders/{id}")
    fun getOrder(@AuthenticationPrincipal username: String, @PathVariable id: UUID): OrderResponse =
        orderService.getOrderForUser(id, username)

    @PutMapping("/orders/{id}")
    fun updateOrder(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateOrderRequest
    ): OrderResponse = orderService.updateOrder(id, username, request)

    @DeleteMapping("/orders/{id}")
    fun deleteOrder(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        orderService.deleteOrder(id, username)
        return ResponseEntity.noContent().build()
    }

    @PatchMapping("/orders/{id}/assign")
    fun assign(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @RequestBody request: AssignRequest): OrderResponse =
        orderService.assign(id, username, request)

    /** Post a timeline update (or internal note), optionally changing the status in the same step. */
    @PostMapping("/orders/{id}/updates")
    fun addUpdate(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: OrderUpdateRequest
    ): OrderResponse = orderService.addUpdate(id, username, request)

    @PatchMapping("/orders/{id}/status")
    fun updateStatus(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateStatusRequest
    ): OrderResponse = orderService.updateStatus(id, username, request)

    // ── Team ─────────────────────────────────────────────────────────────────

    @GetMapping("/team")
    fun team(@AuthenticationPrincipal username: String): List<EmployeeResponse> = employeeService.list(username)

    @PostMapping("/team")
    fun addEmployee(@AuthenticationPrincipal username: String, @Valid @RequestBody request: CreateEmployeeRequest): ResponseEntity<EmployeeResponse> =
        ResponseEntity.status(201).body(employeeService.create(username, request))

    @PutMapping("/team/{id}")
    fun updateEmployee(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateEmployeeRequest
    ): EmployeeResponse = employeeService.update(username, id, request)

    @PatchMapping("/team/{id}/password")
    fun resetEmployeePassword(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: ResetPasswordRequest
    ): ResponseEntity<Void> {
        employeeService.resetPassword(username, id, request)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("/team/{id}")
    fun deleteEmployee(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        employeeService.delete(username, id)
        return ResponseEntity.noContent().build()
    }

    // ── Teams ────────────────────────────────────────────────────────────────

    @GetMapping("/teams")
    fun teams(@AuthenticationPrincipal username: String): List<TeamResponse> = teamService.list(username)

    @PostMapping("/teams")
    fun createTeam(@AuthenticationPrincipal username: String, @Valid @RequestBody request: TeamRequest): ResponseEntity<TeamResponse> =
        ResponseEntity.status(201).body(teamService.create(username, request))

    @PutMapping("/teams/{id}")
    fun updateTeam(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @Valid @RequestBody request: TeamRequest): TeamResponse =
        teamService.update(username, id, request)

    @DeleteMapping("/teams/{id}")
    fun deleteTeam(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        teamService.delete(username, id)
        return ResponseEntity.noContent().build()
    }

    // ── Chat ─────────────────────────────────────────────────────────────────

    @GetMapping("/chat/channels")
    fun channels(@AuthenticationPrincipal username: String): List<ChannelResponse> = chatService.channels(username)

    @PostMapping("/chat/direct")
    fun openDirect(@AuthenticationPrincipal username: String, @RequestBody request: OpenDirectRequest): ChannelResponse =
        chatService.openDirect(username, request)

    @PostMapping("/chat/groups")
    fun createGroup(@AuthenticationPrincipal username: String, @Valid @RequestBody request: GroupRequest): ResponseEntity<ChannelResponse> =
        ResponseEntity.status(201).body(chatService.createGroup(username, request))

    @PutMapping("/chat/groups/{id}")
    fun updateGroup(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @Valid @RequestBody request: GroupRequest): ChannelResponse =
        chatService.updateGroup(username, id, request)

    @PostMapping("/chat/groups/{id}/leave")
    fun leaveGroup(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        chatService.leaveGroup(username, id)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("/chat/groups/{id}")
    fun deleteGroup(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        chatService.deleteGroup(username, id)
        return ResponseEntity.noContent().build()
    }

    /** Newest page by default; `before` for older history; `since` (an `updatedAt`) for new and changed messages. */
    @GetMapping("/chat/channels/{id}/messages")
    fun messages(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) since: LocalDateTime?,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) before: LocalDateTime?,
        @RequestParam(defaultValue = "50") limit: Int
    ): MessagesPage = chatService.messages(username, id, since, before, limit)

    @GetMapping("/chat/channels/{id}/pins")
    fun pins(@AuthenticationPrincipal username: String, @PathVariable id: UUID): List<ChatMessageResponse> =
        chatService.pinned(username, id)

    @PostMapping("/chat/channels/{id}/messages")
    fun postMessage(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: PostMessageRequest
    ): ResponseEntity<ChatMessageResponse> = ResponseEntity.status(201).body(chatService.post(username, id, request))

    @PostMapping("/chat/channels/{id}/polls")
    fun createPoll(
        @AuthenticationPrincipal username: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: CreatePollRequest
    ): ResponseEntity<ChatMessageResponse> = ResponseEntity.status(201).body(chatService.createPoll(username, id, request))

    @PostMapping("/chat/channels/{id}/read")
    fun markRead(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        chatService.markRead(username, id)
        return ResponseEntity.noContent().build()
    }

    @PutMapping("/chat/messages/{id}")
    fun editMessage(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @Valid @RequestBody request: EditMessageRequest): ChatMessageResponse =
        chatService.edit(username, id, request)

    @DeleteMapping("/chat/messages/{id}")
    fun deleteMessage(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        chatService.deleteMessage(username, id)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/chat/messages/{id}/reactions")
    fun react(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @Valid @RequestBody request: ReactRequest): ChatMessageResponse =
        chatService.react(username, id, request)

    @PutMapping("/chat/messages/{id}/pin")
    fun pin(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @RequestBody request: PinRequest): ChatMessageResponse =
        chatService.pin(username, id, request)

    @PostMapping("/chat/polls/{id}/vote")
    fun vote(@AuthenticationPrincipal username: String, @PathVariable id: UUID, @RequestBody request: VoteRequest): ChatMessageResponse =
        chatService.vote(username, id, request)

    @PostMapping("/chat/polls/{id}/close")
    fun closePoll(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ChatMessageResponse =
        chatService.closePoll(username, id)

    // ── Analytics ────────────────────────────────────────────────────────────

    @GetMapping("/analytics")
    fun analytics(@AuthenticationPrincipal username: String, @RequestParam(defaultValue = "14") days: Int): AnalyticsResponse =
        orderService.analytics(username, days)

    // ── Company profile ──────────────────────────────────────────────────────

    @GetMapping("/company")
    fun company(@AuthenticationPrincipal username: String): OrgResponse = employeeService.company(username)

    @PutMapping("/company")
    fun updateCompany(@AuthenticationPrincipal username: String, @Valid @RequestBody request: UpdateOrgRequest): OrgResponse =
        employeeService.updateCompany(username, request)
}
