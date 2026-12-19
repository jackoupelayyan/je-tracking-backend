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

    /** Creates a company; returns its admin's username and token. */
    private fun newOrg(adminToken: String): Pair<String, String> {
        val username = "org_" + UUID.randomUUID().toString().take(8)
        mvc.perform(
            post("/api/admin/orgs").auth(adminToken).json(
                mapOf("name" to "Acme $username", "adminFullName" to "Ada Admin", "adminUsername" to username, "adminPassword" to "password123")
            )
        ).andExpect(status().isCreated)
        return username to login(username, "password123")
    }

    /** Adds an employee with the given role; returns (id, token). */
    private fun newEmployee(orgAdmin: String, role: String, fullName: String = "Dan Driver"): Pair<String, String> {
        val username = role.lowercase() + "_" + UUID.randomUUID().toString().take(8)
        val id = mvc.perform(
            post("/api/org/team").auth(orgAdmin)
                .json(mapOf("fullName" to fullName, "username" to username, "password" to "password123", "role" to role))
        ).andExpect(status().isCreated).body()["id"].asText()
        return id to login(username, "password123")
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
            post("/api/admin/orgs").auth(admin).json(
                mapOf("name" to "Dup", "adminFullName" to "X", "adminUsername" to username, "adminPassword" to "password123")
            )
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
            .first { it["name"].asText() == "Acme $username" }["id"].asText()
        mvc.perform(delete("/api/admin/orgs/$orgId").auth(admin)).andExpect(status().isNoContent)
        mvc.perform(get("/api/org/orders").auth(org)).andExpect(status().isUnauthorized)
    }

    @Test
    fun `employees, roles, assignment and internal notes`() {
        val admin = login("superadmin", "admin123")
        val (_, orgAdmin) = newOrg(admin)
        val (driverId, driver) = newEmployee(orgAdmin, "DRIVER", "Dan Driver")
        val (_, otherDriver) = newEmployee(orgAdmin, "DRIVER", "Olga Other")
        val (_, dispatcher) = newEmployee(orgAdmin, "DISPATCHER", "Dee Dispatch")

        // Only admins manage the team; everyone can see it.
        mvc.perform(post("/api/org/team").auth(dispatcher)
            .json(mapOf("fullName" to "X", "username" to "nope_x1", "password" to "password123", "role" to "DRIVER")))
            .andExpect(status().isForbidden)
        assertEquals(4, mvc.perform(get("/api/org/team").auth(driver)).andExpect(status().isOk).body().size())

        // Dispatcher creates an order assigned to the driver; drivers can't create orders.
        mvc.perform(post("/api/org/orders").auth(driver).json(mapOf("customerName" to "A", "origin" to "A", "destination" to "B")))
            .andExpect(status().isForbidden)
        val order = mvc.perform(
            post("/api/org/orders").auth(dispatcher)
                .json(mapOf("customerName" to "Cara Customer", "origin" to "A", "destination" to "B", "assignedToId" to driverId))
        ).andExpect(status().isCreated).body()
        val id = order["id"].asText()
        assertEquals("Dan Driver", order["assignedTo"]["fullName"].asText())
        assertEquals("Dee Dispatch", order["createdByName"].asText())

        // Drivers see only their own orders.
        assertEquals(1, mvc.perform(get("/api/org/orders").auth(driver)).body().size())
        assertEquals(0, mvc.perform(get("/api/org/orders").auth(otherDriver)).body().size())
        mvc.perform(get("/api/org/orders/$id").auth(otherDriver)).andExpect(status().isNotFound)
        assertEquals(1, mvc.perform(get("/api/org/orders?assignee=$driverId").auth(dispatcher)).body().size())
        assertEquals(0, mvc.perform(get("/api/org/orders?assignee=unassigned").auth(dispatcher)).body().size())

        // The driver posts a public update and an internal note; neither can be done by the other driver.
        mvc.perform(post("/api/org/orders/$id/updates").auth(driver)
            .json(mapOf("message" to "On the way", "status" to "OUT_FOR_DELIVERY"))).andExpect(status().isOk)
        val afterNote = mvc.perform(post("/api/org/orders/$id/updates").auth(driver)
            .json(mapOf("message" to "Gate code 1234", "internalNote" to true))).andExpect(status().isOk).body()
        assertEquals("Dan Driver", afterNote["updates"].last()["authorName"].asText())
        mvc.perform(post("/api/org/orders/$id/updates").auth(otherDriver).json(mapOf("message" to "x")))
            .andExpect(status().isNotFound)
        mvc.perform(delete("/api/org/orders/$id").auth(driver)).andExpect(status().isForbidden)

        // Public page: no internal notes, no assignment notes, no employee names.
        val public = mvc.perform(get("/api/track/${order["trackingNumber"].asText()}")).andExpect(status().isOk).body()
        val text = public.toString()
        assertFalse(text.contains("Gate code"))
        assertFalse(text.contains("Dan Driver"))
        assertFalse(text.contains("authorName"))
        assertEquals(2, public["updates"].size(), "'Order created' + 'On the way'")

        // Activity feed and per-employee stats.
        val activity = mvc.perform(get("/api/org/activity").auth(orgAdmin)).andExpect(status().isOk).body()
        assertEquals("Gate code 1234", activity[0]["message"].asText())
        val dan = mvc.perform(get("/api/org/team").auth(orgAdmin)).body().first { it["id"].asText() == driverId }
        assertEquals(1, dan["activeAssigned"].asInt())
        assertEquals(2, dan["updatesPosted"].asInt())

        // Deactivating the driver ends their session at once; deleting keeps the order, unassigned.
        mvc.perform(put("/api/org/team/$driverId").auth(orgAdmin)
            .json(mapOf("fullName" to "Dan Driver", "role" to "DRIVER", "active" to false))).andExpect(status().isOk)
        mvc.perform(get("/api/org/orders").auth(driver)).andExpect(status().isUnauthorized)
        mvc.perform(delete("/api/org/team/$driverId").auth(orgAdmin)).andExpect(status().isNoContent)
        val kept = mvc.perform(get("/api/org/orders/$id").auth(orgAdmin)).andExpect(status().isOk).body()
        assertTrue(kept["assignedTo"].isNull)
    }

    @Test
    fun `a company always keeps an admin`() {
        val admin = login("superadmin", "admin123")
        val (_, orgAdmin) = newOrg(admin)
        val me = mvc.perform(get("/api/auth/me").auth(orgAdmin)).body()
        mvc.perform(put("/api/org/team/${me["id"].asText()}").auth(orgAdmin)
            .json(mapOf("fullName" to "Ada", "role" to "DRIVER", "active" to true))).andExpect(status().isBadRequest)
        mvc.perform(delete("/api/org/team/${me["id"].asText()}").auth(orgAdmin)).andExpect(status().isBadRequest)

        // Company profile: admins edit, others read.
        val (_, dispatcher) = newEmployee(orgAdmin, "DISPATCHER")
        mvc.perform(put("/api/org/company").auth(dispatcher).json(mapOf("name" to "Hack"))).andExpect(status().isForbidden)
        val company = mvc.perform(put("/api/org/company").auth(orgAdmin)
            .json(mapOf("name" to "Acme Renamed", "phone" to "+1 555", "address" to "1 Main St"))).andExpect(status().isOk).body()
        assertEquals(2, company["employeeCount"].asInt())
        assertEquals("Acme Renamed", mvc.perform(get("/api/org/company").auth(dispatcher)).body()["name"].asText())
    }

    @Test
    fun `teams, several admins, and internal chat`() {
        val admin = login("superadmin", "admin123")
        val (_, orgAdmin) = newOrg(admin)
        val (_, admin2) = newEmployee(orgAdmin, "ORG_ADMIN", "Second Admin")
        val (northDriverId, northDriver) = newEmployee(orgAdmin, "DRIVER", "Nora North")
        val (southDriverId, southDriver) = newEmployee(admin2, "DRIVER", "Sam South")   // a second admin can manage the team too

        // Two teams; a person can be in several.
        val north = mvc.perform(post("/api/org/teams").auth(orgAdmin)
            .json(mapOf("name" to "North", "description" to "North region", "memberIds" to listOf(northDriverId))))
            .andExpect(status().isCreated).body()["id"].asText()
        val south = mvc.perform(post("/api/org/teams").auth(admin2)
            .json(mapOf("name" to "South", "memberIds" to listOf(southDriverId, northDriverId))))
            .andExpect(status().isCreated).body()["id"].asText()
        mvc.perform(post("/api/org/teams").auth(northDriver).json(mapOf("name" to "Nope"))).andExpect(status().isForbidden)
        mvc.perform(post("/api/org/teams").auth(orgAdmin).json(mapOf("name" to "north"))).andExpect(status().isConflict)
        val nora = mvc.perform(get("/api/org/team").auth(orgAdmin)).body().first { it["id"].asText() == northDriverId }
        assertEquals(2, nora["teams"].size())

        // Orders can belong to a team and be filtered by it.
        val orderId = mvc.perform(post("/api/org/orders").auth(orgAdmin)
            .json(mapOf("customerName" to "Tia Team", "origin" to "A", "destination" to "B", "teamId" to north)))
            .andExpect(status().isCreated).body().let { assertEquals("North", it["team"]["name"].asText()); it["id"].asText() }
        assertEquals(1, mvc.perform(get("/api/org/orders?team=$north").auth(orgAdmin)).body().size())
        assertEquals(0, mvc.perform(get("/api/org/orders?team=$south").auth(orgAdmin)).body().size())

        // Channels: General for all; team channels for members (+ admins).
        fun channels(token: String) = mvc.perform(get("/api/org/chat/channels").auth(token)).andExpect(status().isOk).body()
        val samChannels = channels(southDriver).map { it["name"].asText() }
        assertEquals(listOf("General", "Announcements", "South"), samChannels)
        assertEquals(listOf("General", "Announcements", "North", "South"), channels(orgAdmin).map { it["name"].asText() })
        val northChannel = channels(orgAdmin).first { it["name"].asText() == "North" }["id"].asText()
        mvc.perform(get("/api/org/chat/channels/$northChannel/messages").auth(southDriver)).andExpect(status().isNotFound)
        mvc.perform(post("/api/org/chat/channels/$northChannel/messages").auth(southDriver).json(mapOf("body" to "hi")))
            .andExpect(status().isNotFound)

        // Post, unread counts, mark read, polling with `after`.
        val general = channels(orgAdmin).first { it["type"].asText() == "GENERAL" }["id"].asText()
        val first = mvc.perform(post("/api/org/chat/channels/$general/messages").auth(orgAdmin).json(mapOf("body" to "Morning all!")))
            .andExpect(status().isCreated).body()
        assertEquals(1, channels(southDriver).first { it["id"].asText() == general }["unread"].asInt())
        assertEquals(0, channels(orgAdmin).first { it["id"].asText() == general }["unread"].asInt(), "own messages aren't unread")
        mvc.perform(post("/api/org/chat/channels/$general/messages").auth(southDriver).json(mapOf("body" to "Morning!")))
        val polled = mvc.perform(get("/api/org/chat/channels/$general/messages").param("since", first["updatedAt"].asText()).auth(orgAdmin)).body()
        assertEquals(listOf("Morning!"), polled["messages"].map { it["body"].asText() })
        mvc.perform(post("/api/org/chat/channels/$general/read").auth(southDriver)).andExpect(status().isNoContent)
        assertEquals(0, channels(southDriver).first { it["id"].asText() == general }["unread"].asInt())
        mvc.perform(post("/api/org/chat/channels/$general/messages").auth(orgAdmin).json(mapOf("body" to "  "))).andExpect(status().isBadRequest)

        // Direct messages: private to the two people; opening twice gives the same conversation.
        val dm = mvc.perform(post("/api/org/chat/direct").auth(northDriver).json(mapOf("userId" to southDriverId))).andExpect(status().isOk).body()
        assertEquals("Sam South", dm["name"].asText())
        val dmAgain = mvc.perform(post("/api/org/chat/direct").auth(southDriver).json(mapOf("userId" to northDriverId))).body()
        assertEquals(dm["id"].asText(), dmAgain["id"].asText())
        val dmMsg = mvc.perform(post("/api/org/chat/channels/${dm["id"].asText()}/messages").auth(northDriver).json(mapOf("body" to "Swap shifts?")))
            .andExpect(status().isCreated).body()
        mvc.perform(get("/api/org/chat/channels/${dm["id"].asText()}/messages").auth(orgAdmin)).andExpect(status().isNotFound)

        // Deleting messages: own yes, others' no (unless admin).
        mvc.perform(delete("/api/org/chat/messages/${first["id"].asText()}").auth(southDriver)).andExpect(status().isForbidden)
        mvc.perform(delete("/api/org/chat/messages/${dmMsg["id"].asText()}").auth(northDriver)).andExpect(status().isNoContent)

        // Removing a person keeps their messages; deleting a team keeps its orders.
        mvc.perform(delete("/api/org/team/$southDriverId").auth(orgAdmin)).andExpect(status().isNoContent)
        val history = mvc.perform(get("/api/org/chat/channels/$general/messages").auth(orgAdmin)).body()["messages"]
        assertTrue(history.any { it["body"].asText() == "Morning!" && it["authorName"].isNull })
        mvc.perform(delete("/api/org/teams/$north").auth(orgAdmin)).andExpect(status().isNoContent)
        assertTrue(mvc.perform(get("/api/org/orders/$orderId").auth(orgAdmin)).body()["team"].isNull)

        // The super admin can add another admin, and delete a company with all its chat.
        val orgId = mvc.perform(get("/api/admin/orgs").auth(admin)).body().first { it["employeeCount"].asInt() == 3 && it["orderCount"].asInt() == 1 }["id"].asText()
        mvc.perform(post("/api/admin/orgs/$orgId/users").auth(admin)
            .json(mapOf("fullName" to "Rescue Admin", "username" to "rescue_" + UUID.randomUUID().toString().take(6), "password" to "password123", "role" to "ORG_ADMIN")))
            .andExpect(status().isCreated)
        mvc.perform(delete("/api/admin/orgs/$orgId").auth(admin)).andExpect(status().isNoContent)
        mvc.perform(get("/api/org/chat/channels").auth(orgAdmin)).andExpect(status().isUnauthorized)
    }

    @Test
    fun `groups, announcements, polls, reactions, replies, edits, pins, mentions and notifications`() {
        val admin = login("superadmin", "admin123")
        val (_, boss) = newOrg(admin)
        val (aliceId, alice) = newEmployee(boss, "DISPATCHER", "Alice Able")
        val (bobId, bob) = newEmployee(boss, "DRIVER", "Bob Baker")
        val (_, carl) = newEmployee(boss, "DRIVER", "Carl Cole")
        val bobUser = mvc.perform(get("/api/auth/me").auth(bob)).body()["username"].asText()
        fun channels(t: String) = mvc.perform(get("/api/org/chat/channels").auth(t)).andExpect(status().isOk).body()
        fun notes(t: String) = mvc.perform(get("/api/notifications").auth(t)).andExpect(status().isOk).body()

        // Group: private to its members; creator manages it; added people are notified.
        val group = mvc.perform(post("/api/org/chat/groups").auth(alice)
            .json(mapOf("name" to "Morning crew", "description" to "6am starts", "memberIds" to listOf(bobId))))
            .andExpect(status().isCreated).body()
        val gid = group["id"].asText()
        assertEquals(2, group["memberCount"].asInt())
        assertTrue(group["canManage"].asBoolean())
        assertTrue(notes(bob)["items"].any { it["type"].asText() == "ADDED_TO_GROUP" })
        assertFalse(channels(carl).any { it["id"].asText() == gid })
        mvc.perform(put("/api/org/chat/groups/$gid").auth(bob).json(mapOf("name" to "Hijack"))).andExpect(status().isForbidden)

        // Mention + reply + reaction + edit + pin, and change polling picks every change up.
        val m1 = mvc.perform(post("/api/org/chat/channels/$gid/messages").auth(alice).json(mapOf("body" to "@$bobUser can you take TRK-AAAA2222?")))
            .andExpect(status().isCreated).body()
        assertTrue(notes(bob)["items"].any { it["type"].asText() == "MENTION" })
        val cursor = m1["updatedAt"].asText()
        val reply = mvc.perform(post("/api/org/chat/channels/$gid/messages").auth(bob)
            .json(mapOf("body" to "Yes!", "replyToId" to m1["id"].asText()))).andExpect(status().isCreated).body()
        assertEquals(m1["id"].asText(), reply["replyTo"]["id"].asText())
        val reacted = mvc.perform(post("/api/org/chat/messages/${m1["id"].asText()}/reactions").auth(bob).json(mapOf("emoji" to "👍"))).body()
        assertEquals(1, reacted["reactions"][0]["count"].asInt())
        mvc.perform(put("/api/org/chat/messages/${m1["id"].asText()}").auth(bob).json(mapOf("body" to "hacked"))).andExpect(status().isForbidden)
        val edited = mvc.perform(put("/api/org/chat/messages/${m1["id"].asText()}").auth(alice).json(mapOf("body" to "@$bobUser can you take it?"))).body()
        assertFalse(edited["editedAt"].isNull)
        mvc.perform(put("/api/org/chat/messages/${m1["id"].asText()}/pin").auth(bob).json(mapOf("pinned" to true))).andExpect(status().isOk)
        assertEquals(1, mvc.perform(get("/api/org/chat/channels/$gid/pins").auth(alice)).body().size())
        val changes = mvc.perform(get("/api/org/chat/channels/$gid/messages").param("since", cursor).auth(alice)).body()["messages"]
        val m1Now = changes.first { it["id"].asText() == m1["id"].asText() }
        assertTrue(m1Now["pinned"].asBoolean() && m1Now["reactions"].size() == 1 && !m1Now["editedAt"].isNull)

        // Delete keeps a placeholder so replies still make sense.
        mvc.perform(delete("/api/org/chat/messages/${m1["id"].asText()}").auth(alice)).andExpect(status().isNoContent)
        val afterDelete = mvc.perform(get("/api/org/chat/channels/$gid/messages").auth(bob)).body()["messages"]
        assertTrue(afterDelete.first { it["id"].asText() == m1["id"].asText() }["deleted"].asBoolean())
        assertTrue(afterDelete.first { it["id"].asText() == reply["id"].asText() }["replyTo"]["deleted"].asBoolean())

        // Polls: single choice, re-vote replaces, close stops voting.
        val pollMsg = mvc.perform(post("/api/org/chat/channels/$gid/polls").auth(alice)
            .json(mapOf("question" to "Lunch?", "options" to listOf("Pizza", "Sushi", " "), "multipleChoice" to false)))
            .andExpect(status().isCreated).body()
        val poll = pollMsg["poll"]
        assertEquals(2, poll["options"].size())
        val pizza = poll["options"][0]["id"].asText(); val sushi = poll["options"][1]["id"].asText()
        mvc.perform(post("/api/org/chat/polls/${poll["id"].asText()}/vote").auth(bob).json(mapOf("optionIds" to listOf(pizza, sushi)))).andExpect(status().isBadRequest)
        mvc.perform(post("/api/org/chat/polls/${poll["id"].asText()}/vote").auth(bob).json(mapOf("optionIds" to listOf(pizza))))
        val revote = mvc.perform(post("/api/org/chat/polls/${poll["id"].asText()}/vote").auth(bob).json(mapOf("optionIds" to listOf(sushi)))).body()["poll"]
        assertEquals(listOf(0, 1), revote["options"].map { it["votes"].asInt() })
        assertEquals(1, revote["totalVoters"].asInt())
        mvc.perform(post("/api/org/chat/polls/${poll["id"].asText()}/close").auth(bob)).andExpect(status().isForbidden)
        mvc.perform(post("/api/org/chat/polls/${poll["id"].asText()}/close").auth(alice)).andExpect(status().isOk)
        mvc.perform(post("/api/org/chat/polls/${poll["id"].asText()}/vote").auth(bob).json(mapOf("optionIds" to listOf(pizza)))).andExpect(status().isBadRequest)

        // Announcements: only admins post; everyone is notified.
        val ann = channels(boss).first { it["type"].asText() == "ANNOUNCEMENT" }
        assertFalse(channels(carl).first { it["type"].asText() == "ANNOUNCEMENT" }["canPost"].asBoolean())
        mvc.perform(post("/api/org/chat/channels/${ann["id"].asText()}/messages").auth(alice).json(mapOf("body" to "x"))).andExpect(status().isForbidden)
        mvc.perform(post("/api/org/chat/channels/${ann["id"].asText()}/messages").auth(boss).json(mapOf("body" to "Office closed Friday"))).andExpect(status().isCreated)
        val carlNotes = notes(carl)
        assertTrue(carlNotes["unread"].asInt() >= 1 && carlNotes["items"][0]["type"].asText() == "ANNOUNCEMENT")
        mvc.perform(post("/api/notifications/read-all").auth(carl)).andExpect(status().isNoContent)
        assertEquals(0, notes(carl)["unread"].asInt())

        // Order assignment notifies the driver; analytics counts the delivery.
        val order = mvc.perform(post("/api/org/orders").auth(alice)
            .json(mapOf("customerName" to "Dee", "origin" to "A", "destination" to "B", "assignedToId" to bobId, "estimatedDelivery" to java.time.LocalDate.now().plusDays(1).toString())))
            .andExpect(status().isCreated).body()
        assertTrue(notes(bob)["items"].any { it["type"].asText() == "ORDER_ASSIGNED" })
        mvc.perform(post("/api/org/orders/${order["id"].asText()}/updates").auth(bob).json(mapOf("message" to "Done", "status" to "DELIVERED")))
        val stats = mvc.perform(get("/api/org/analytics?days=7").auth(boss)).andExpect(status().isOk).body()
        assertEquals(7, stats["days"].size())
        assertEquals(1, stats["days"].last()["delivered"].asInt())
        assertEquals(1.0, stats["onTimeRate"].asDouble())
        assertEquals("Bob Baker", stats["topDrivers"][0]["name"].asText())

        // Members can leave; the last one leaving deletes the group.
        mvc.perform(post("/api/org/chat/groups/$gid/leave").auth(bob)).andExpect(status().isNoContent)
        mvc.perform(get("/api/org/chat/channels/$gid/messages").auth(bob)).andExpect(status().isNotFound)
        mvc.perform(post("/api/org/chat/groups/$gid/leave").auth(alice)).andExpect(status().isNoContent)
        assertFalse(channels(boss).any { it["id"].asText() == gid })
        assertNotNull(aliceId)
    }

    @Test
    fun `super admin switches features, limits employees and suspends a company`() {
        val admin = login("superadmin", "admin123")
        val (_, boss) = newOrg(admin)
        val (_, driver) = newEmployee(boss, "DRIVER")
        val orgId = mvc.perform(get("/api/auth/me").auth(boss)).body()["orgId"].asText()

        // Turn chat + teams off, cap at 2 employees.
        val settings = mvc.perform(put("/api/admin/orgs/$orgId/settings").auth(admin)
            .json(mapOf("active" to true, "maxEmployees" to 2, "features" to listOf("ANNOUNCEMENTS", "POLLS", "INTERNAL_NOTES", "ANALYTICS", "EXPORT"))))
            .andExpect(status().isOk).body()
        assertFalse(settings["features"].map { it.asText() }.contains("CHAT"))
        assertFalse(mvc.perform(get("/api/auth/me").auth(boss)).body()["features"].map { it.asText() }.contains("CHAT"))
        mvc.perform(get("/api/org/chat/channels").auth(boss)).andExpect(status().isForbidden)
        mvc.perform(get("/api/org/teams").auth(boss)).andExpect(status().isForbidden)
        mvc.perform(post("/api/org/team").auth(boss)
            .json(mapOf("fullName" to "Third", "username" to "third_" + UUID.randomUUID().toString().take(6), "password" to "password123", "role" to "DRIVER")))
            .andExpect(status().isBadRequest)
        mvc.perform(put("/api/admin/orgs/$orgId/settings").auth(admin).json(mapOf("active" to true, "features" to listOf("INTERNAL_NOTES"))))
            .andExpect(status().isOk)
        mvc.perform(get("/api/org/analytics").auth(boss)).andExpect(status().isForbidden)

        // Suspend: existing sessions stop working and nobody can sign in.
        mvc.perform(put("/api/admin/orgs/$orgId/settings").auth(admin).json(mapOf("active" to false))).andExpect(status().isOk)
        mvc.perform(get("/api/org/orders").auth(driver)).andExpect(status().isUnauthorized)
        val bossName = mvc.perform(get("/api/admin/orgs/$orgId/users").auth(admin)).body().first { it["role"].asText() == "ORG_ADMIN" }["username"].asText()
        val err = mvc.perform(post("/api/auth/login").json(mapOf("username" to bossName, "password" to "password123")))
            .andExpect(status().isUnauthorized).body()
        assertTrue(err["message"].asText().contains("suspended"))
        mvc.perform(put("/api/admin/orgs/$orgId/settings").auth(admin).json(mapOf("active" to true))).andExpect(status().isOk)
        login(bossName, "password123")
    }
}
