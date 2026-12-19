package com.ordertracker.services

import com.ordertracker.dto.NotificationResponse
import com.ordertracker.dto.NotificationsPage
import com.ordertracker.exceptions.NotFoundException
import com.ordertracker.models.AppUser
import com.ordertracker.models.Notification
import com.ordertracker.models.NotificationType
import com.ordertracker.repositories.NotificationRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

@Service
@Transactional
class NotificationService(
    private val repository: NotificationRepository,
    private val currentUser: CurrentUser
) {
    fun notify(users: Collection<AppUser>, type: NotificationType, title: String, body: String? = null, link: String? = null) {
        val text = body?.replace(Regex("\\s+"), " ")?.let { if (it.length > 280) it.take(279) + "…" else it }
        repository.saveAll(users.filter { it.active }.distinctBy { it.id }.map {
            Notification(user = it, type = type, title = title.take(200), body = text, link = link)
        })
    }

    @Transactional(readOnly = true)
    fun list(username: String, limit: Int): NotificationsPage {
        val me = currentUser.load(username)
        val items = repository.latestFor(me.id!!, PageRequest.of(0, limit.coerceIn(1, 100))).map {
            NotificationResponse(it.id!!, it.type, it.title, it.body, it.link, it.createdAt, it.readAt != null)
        }
        return NotificationsPage(repository.countByUserIdAndReadAtIsNull(me.id), items)
    }

    fun markRead(username: String, id: UUID) {
        val me = currentUser.load(username)
        val n = repository.findById(id).filter { it.user.id == me.id }.orElseThrow { NotFoundException("Notification not found") }
        if (n.readAt == null) n.readAt = LocalDateTime.now()
    }

    fun markAllRead(username: String) {
        repository.markAllRead(currentUser.load(username).id!!, LocalDateTime.now())
    }
}
