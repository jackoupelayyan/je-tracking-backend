package com.ordertracker.repositories

import com.ordertracker.models.OrderUpdate
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import java.util.UUID

interface AuthorCount {
    val authorId: UUID
    val count: Long
}

@Repository
interface OrderUpdateRepository : JpaRepository<OrderUpdate, UUID> {
    @EntityGraph(attributePaths = ["order", "author"])
    @Query("select u from OrderUpdate u where u.order.organization.id = :orgId order by u.createdAt desc")
    fun findRecentForOrg(orgId: UUID, page: Pageable): List<OrderUpdate>

    @Query(
        "select u.author.id as authorId, count(u) as count from OrderUpdate u " +
            "where u.order.organization.id = :orgId and u.author is not null group by u.author.id"
    )
    fun countByAuthorForOrg(orgId: UUID): List<AuthorCount>

    @Modifying
    @Query("update OrderUpdate u set u.author = null where u.author.id = :userId")
    fun clearAuthor(userId: UUID)
}
