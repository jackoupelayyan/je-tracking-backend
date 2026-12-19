package com.ordertracker.controllers

import com.ordertracker.dto.NotificationsPage
import com.ordertracker.services.NotificationService
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/notifications")
class NotificationController(private val notifications: NotificationService) {

    @GetMapping
    fun list(@AuthenticationPrincipal username: String, @RequestParam(defaultValue = "30") limit: Int): NotificationsPage =
        notifications.list(username, limit)

    @PostMapping("/{id}/read")
    fun read(@AuthenticationPrincipal username: String, @PathVariable id: UUID): ResponseEntity<Void> {
        notifications.markRead(username, id)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/read-all")
    fun readAll(@AuthenticationPrincipal username: String): ResponseEntity<Void> {
        notifications.markAllRead(username)
        return ResponseEntity.noContent().build()
    }
}
