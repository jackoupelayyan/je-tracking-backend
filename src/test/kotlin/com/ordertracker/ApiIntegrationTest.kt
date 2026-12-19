package com.ordertracker

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {
    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var mapper: ObjectMapper

    private fun MockHttpServletRequestBuilder.json(body: Any) =
        contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body))

    private fun MockHttpServletRequestBuilder.auth(token: String) = header("Authorization", "Bearer $token")

    private fun ResultActions.body(): JsonNode = mapper.readTree(andReturn().response.contentAsString)

    private fun login(username: String, password: String): String =
        mvc.perform(post("/api/auth/login").json(mapOf("username" to username, "password" to password)))
            .andExpect(status().isOk).body()["token"].asText()

    private fun newOrg(adminToken: String): Pair<String, String> {
        val username = "org_" + UUID.randomUUID().toString().take(8)
        mvc.perform(
            post("/api/admin/orgs").auth(adminToken)
                .json(mapOf("name" to "Acme $username", "username" to username, "password" to "password123"))
        ).andExpect(status().isCreated)
        return username to login(username, "password123")
    }

    @Test
    fun `full order lifecycle and public privacy`() {
        val admin = login("superadmin", "admin123")
        val (_, org) = newOrg(admin)

        val created = mvc.perform(
            post("/api/org/orders").auth(org).json(
                mapOf(
                    "customerName" to "John Michael Doe", "customerPhone" to "+1 555 0100",
                    "customerEmail" to "john@example.com", "origin" to "New York", "destination" to "Boston",
                    "estimatedDelivery" to "2027-01-05"
                )
            )
        ).andExpect(status().isCreated).body()
        val id = created["id"].asText()
        val tracking = created["trackingNumber"].asText()
        assertTrue(tracking.matches(Regex("TRK-[A-Z0-9]{8}")))
        assertEquals(1, created["updates"].size(), "creation is logged on the timeline")

        val afterUpdate = mvc.perform(
            post("/api/org/orders/$id/updates").auth(org)
                .json(mapOf("message" to "Left the depot", "location" to "NYC Hub", "status" to "IN_TRANSIT"))
        ).andExpect(status().isOk).body()
        assertEquals("IN_TRANSIT", afterUpdate["status"].asText())
        assertEquals(2, afterUpdate["updates"].size())

        mvc.perform(patch("/api/org/orders/$id/status").auth(org).json(mapOf("status" to "DELIVERED")))
            .andExpect(status().isOk)

        val stats = mvc.perform(get("/api/org/stats").auth(org)).andExpect(status().isOk).body()
        assertEquals(1, stats["byStatus"]["DELIVERED"].asInt())

        // Public view: no login, lower-case input accepted, contact details hidden, name shortened.
        val public = mvc.perform(get("/api/track/${tracking.lowercase()}")).andExpect(status().isOk).body()
        assertEquals("John D.", public["customerName"].asText())
        assertFalse(public.has("customerPhone"))
        assertFalse(public.has("customerEmail"))
        assertFalse(public.has("id"))
        assertEquals(3, public["updates"].size())

        mvc.perform(get("/api/org/orders?q=boston").auth(org)).andExpect(status().isOk).body().let {
            assertEquals(1, it.size())
        }
        mvc.perform(get("/api/org/orders?status=PENDING").auth(org)).andExpect(status().isOk).body().let {
            assertEquals(0, it.size())
        }
    }

    @Test
    fun `orgs cannot touch each other's orders`() {
        val admin = login("superadmin", "admin123")
        val (_, orgA) = newOrg(admin)
        val (_, orgB) = newOrg(admin)
        val id = mvc.perform(
            post("/api/org/orders").auth(orgA).json(mapOf("customerName" to "Ann", "origin" to "A", "destination" to "B"))
        ).body()["id"].asText()

        mvc.perform(get("/api/org/orders/$id").auth(orgB)).andExpect(status().isNotFound)
        mvc.perform(delete("/api/org/orders/$id").auth(orgB)).andExpect(status().isNotFound)
        mvc.perform(delete("/api/org/orders/$id").auth(orgA)).andExpect(status().isNoContent)
    }

    @Test
    fun `validation, auth and role errors return JSON with the right status`() {
        mvc.perform(get("/api/org/orders")).andExpect(status().isUnauthorized)
        mvc.perform(post("/api/auth/login").json(mapOf("username" to "superadmin", "password" to "nope")))
            .andExpect(status().isUnauthorized)

        val admin = login("superadmin", "admin123")
        val (username, org) = newOrg(admin)
        mvc.perform(get("/api/admin/orgs").auth(org)).andExpect(status().isForbidden)

        val err = mvc.perform(post("/api/org/orders").auth(org).json(mapOf("customerName" to "", "origin" to "A", "destination" to "B")))
            .andExpect(status().isBadRequest).body()
        assertTrue(err["fieldErrors"].has("customerName"))

        mvc.perform(
            post("/api/admin/orgs").auth(admin).json(mapOf("name" to "Dup", "username" to username, "password" to "password123"))
        ).andExpect(status().isConflict)

        mvc.perform(get("/api/track/TRK-NOPE")).andExpect(status().isNotFound)
    }

    @Test
    fun `deleting an org revokes its token and password changes work`() {
        val admin = login("superadmin", "admin123")
        val (username, org) = newOrg(admin)

        mvc.perform(post("/api/auth/change-password").auth(org)
            .json(mapOf("currentPassword" to "password123", "newPassword" to "newpassword456")))
            .andExpect(status().isNoContent)
        login(username, "newpassword456")

        val orgId = mvc.perform(get("/api/admin/orgs").auth(admin)).body()
            .first { it["username"].asText() == username }["id"].asText()
        mvc.perform(delete("/api/admin/orgs/$orgId").auth(admin)).andExpect(status().isNoContent)
        mvc.perform(get("/api/org/orders").auth(org)).andExpect(status().isUnauthorized)
    }
}
