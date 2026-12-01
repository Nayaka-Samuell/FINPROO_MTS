package com.ecoloop

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.*
import java.util.UUID
import kotlin.test.*

class ApiTest {
    private fun env() = mapOf("DB_URL" to "jdbc:h2:mem:${UUID.randomUUID()};MODE=PostgreSQL;DATABASE_TO_UPPER=false", "JWT_SECRET" to "test-only-ephemeral-secret-at-least-32-characters")
    private suspend fun HttpResponse.json() = Json.parseToJsonElement(bodyAsText()).jsonObject
    private suspend fun HttpResponse.data() = json().getValue("data").jsonObject
    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    private suspend fun ApplicationTestBuilder.register(email: String, name: String = "Eco User"): Pair<String, String> {
        val response = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"$name","email":"$email","password":"password123","city":"DKI Jakarta","district":"Jakarta Selatan"}""")
        }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val data = response.data()
        return data.string("token") to data.getValue("user").jsonObject.string("id")
    }

    @Test fun `authentication profile and standard errors`() = testApplication {
        application { module(env()) }
        val (token, _) = register("SUPPLIER@example.com")
        val profile = client.get("/api/v1/me") { bearerAuth(token) }
        assertEquals(HttpStatusCode.OK, profile.status)
        assertEquals("supplier@example.com", profile.data().string("email"))
        assertFalse(profile.bodyAsText().contains("password"))
        val changed = client.patch("/api/v1/me") {
            bearerAuth(token); contentType(ContentType.Application.Json); setBody("""{"name":"Nama Baru","district":"Jakarta Barat"}""")
        }
        assertEquals("Nama Baru", changed.data().string("name"))
        val login = client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json); setBody("""{"email":"supplier@example.com","password":"password123"}""")
        }
        assertEquals(HttpStatusCode.OK, login.status)
        val wrong = client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json); setBody("""{"email":"supplier@example.com","password":"wrong"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, wrong.status)
        assertEquals("INVALID_CREDENTIALS", wrong.json().getValue("error").jsonObject.string("code"))
        val duplicate = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json); setBody("""{"name":"Again","email":"supplier@example.com","password":"password123","city":"DKI Jakarta","district":"Jakarta Selatan"}""")
        }
        assertEquals(HttpStatusCode.Conflict, duplicate.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth("invalid") }.status)
        val malformed = client.post("/api/v1/auth/login") { contentType(ContentType.Application.Json); setBody("{") }
        assertEquals(HttpStatusCode.BadRequest, malformed.status)
        assertNotNull(malformed.json()["error"])
        val missing = client.get("/does-not-exist")
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertNotNull(missing.json()["error"])
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/listings/not-a-uuid").status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/listings?page=0").status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/listings?limit=101").status)
    }

    @Test fun `full API flow returns inventory transfers feedback and impact`() = testApplication {
        application { module(env()) }
        val (supplier, _) = register("supplier@example.com", "Penyedia Kain")
        val (receiver, _) = register("receiver@example.com", "Pengrajin")
        val categoryResponse = client.get("/api/v1/categories")
        assertEquals(4, categoryResponse.json().getValue("data").jsonArray.size)
        val listing = client.post("/api/v1/listings") {
            bearerAuth(supplier); contentType(ContentType.Application.Json)
            setBody("""{"categoryId":"00000000-0000-0000-0000-000000000001","title":"Kain perca bersih","description":"Untuk kerajinan non-B3","totalKg":10.00,"district":"Jakarta Selatan","pricePerKg":8000,"minOrderKg":1.00,"photos":["https://example.com/material.jpg"]}""")
        }
        assertEquals(HttpStatusCode.Created, listing.status, listing.bodyAsText())
        val listingId = listing.data().string("id")
        assertEquals("Kain Perca", listing.data().string("categoryName"))
        fun assertProjection(data: JsonObject) {
            assertEquals("Kain perca bersih", data.string("listingTitle"))
            assertEquals("Kain Perca", data.string("categoryName"))
            assertEquals("Jakarta Selatan", data.string("listingDistrict"))
            assertEquals("Penyedia Kain", data.string("supplierName"))
            assertEquals("Pengrajin", data.string("receiverName"))
        }
        val reservation = client.post("/api/v1/reservations") {
            bearerAuth(receiver); contentType(ContentType.Application.Json); setBody("""{"listingId":"$listingId","requestedKg":4.00}""")
        }
        assertEquals(HttpStatusCode.Created, reservation.status, reservation.bodyAsText())
        val reservationId = reservation.data().string("id")
        assertEquals("REQUESTED", reservation.data().string("status"))
        assertProjection(reservation.data())
        assertFalse(reservation.bodyAsText().contains("password"))
        val denied = client.post("/api/v1/reservations/$reservationId/approve") { bearerAuth(receiver) }
        assertEquals(HttpStatusCode.Forbidden, denied.status)
        val approved = client.post("/api/v1/reservations/$reservationId/approve") { bearerAuth(supplier) }
        assertEquals(HttpStatusCode.OK, approved.status)
        assertProjection(approved.data())
        val incoming = client.get("/api/v1/reservations?view=incoming") { bearerAuth(supplier) }
        assertProjection(incoming.json().getValue("data").jsonArray.single().jsonObject)
        val tokenResponse = client.post("/api/v1/reservations/$reservationId/handover-token") { bearerAuth(receiver) }
        val handoverToken = tokenResponse.data().string("token")
        val complete = client.post("/api/v1/reservations/$reservationId/complete") {
            bearerAuth(supplier); contentType(ContentType.Application.Json); setBody("""{"handoverToken":"$handoverToken","actualKg":3.80}""")
        }
        assertEquals(HttpStatusCode.OK, complete.status, complete.bodyAsText())
        val transferId = complete.data().string("id")
        assertEquals(reservationId, complete.data().string("reservationId"))
        val outgoing = client.get("/api/v1/reservations?view=outgoing") { bearerAuth(receiver) }
        val completedReservation = outgoing.json().getValue("data").jsonArray.single().jsonObject
        assertProjection(completedReservation)
        assertEquals("COMPLETED", completedReservation.string("status"))
        assertEquals(transferId, completedReservation.string("transferId"))
        val stock = client.get("/api/v1/listings/$listingId").data().getValue("availableKg").jsonPrimitive.content.toBigDecimal()
        assertEquals("6.20".toBigDecimal(), stock)
        val impact = client.get("/api/v1/impact/me") { bearerAuth(supplier) }
        assertEquals("3.80".toBigDecimal(), impact.data().string("totalKg").toBigDecimal())
        assertEquals("1", impact.data().string("transferCount"))
        val feedback = client.post("/api/v1/transfers/$transferId/feedback") {
            bearerAuth(receiver); contentType(ContentType.Application.Json); setBody("""{"status":"USED"}""")
        }
        assertEquals(HttpStatusCode.OK, feedback.status, feedback.bodyAsText())
        assertEquals("USED", feedback.data().string("status"))
        assertEquals(HttpStatusCode.OK, client.delete("/api/v1/listings/$listingId") { bearerAuth(supplier) }.status)
    }

    @Test fun `listing category UUID filter and projections work with other filters and pagination`() = testApplication {
        application { module(env()) }
        val (supplier, _) = register("supplier@example.com")
        val categories = client.get("/api/v1/categories").json().getValue("data").jsonArray.map { it.jsonObject }
        suspend fun create(category: JsonObject, district: String, title: String): String {
            val response = client.post("/api/v1/listings") {
                bearerAuth(supplier); contentType(ContentType.Application.Json)
                setBody("""{"categoryId":"${category.string("id")}","title":"$title","description":"Material non-B3","totalKg":2.50,"district":"$district","pricePerKg":2000,"minOrderKg":0.50}""")
            }
            assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
            assertEquals(category.string("name"), response.data().string("categoryName"))
            return response.data().string("id")
        }
        categories.forEach { create(it, "Jakarta Selatan", "Material ${it.string("name")}") }
        val cardboard = categories.single { it.string("name") == "Kardus Bersih" }
        val cardboardId = cardboard.string("id")
        val westId = create(cardboard, "Jakarta Barat", "Kardus khusus kerajinan")
        val inactiveId = create(cardboard, "Jakarta Selatan", "Kardus tidak aktif")
        assertEquals(HttpStatusCode.OK, client.delete("/api/v1/listings/$inactiveId") { bearerAuth(supplier) }.status)

        suspend fun browse(vararg filters: Pair<String, String>): JsonObject {
            val response = client.get("/api/v1/listings") { url { filters.forEach { (key, value) -> parameters.append(key, value) } } }
            assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
            return response.data()
        }
        val all = browse()
        assertEquals(5, all.getValue("items").jsonArray.size)
        categories.forEach { category ->
            val page = browse("categoryId" to category.string("id"))
            val expected = if (category == cardboard) 2 else 1
            assertEquals(expected, page.string("total").toInt())
            assertEquals(expected, page.getValue("items").jsonArray.size)
            page.getValue("items").jsonArray.forEach {
                assertEquals(category.string("id"), it.jsonObject.string("categoryId"))
                assertEquals(category.string("name"), it.jsonObject.string("categoryName"))
            }
        }
        val first = browse("categoryId" to cardboardId, "limit" to "1", "page" to "1")
        val second = browse("categoryId" to cardboardId, "limit" to "1", "page" to "2")
        assertEquals("2", first.string("total"))
        assertEquals("2", second.string("total"))
        assertNotEquals(first.getValue("items").jsonArray.single(), second.getValue("items").jsonArray.single())
        val combined = browse("categoryId" to cardboardId, "district" to "Jakarta Barat", "q" to "khusus")
        assertEquals("1", combined.string("total"))
        assertEquals(westId, combined.getValue("items").jsonArray.single().jsonObject.string("id"))
        assertEquals("0", browse("categoryId" to UUID.randomUUID().toString()).string("total"))
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/listings") { url { parameters.append("categoryId", "Kardus Bersih") } }.status)
    }

    @Test fun `listings carry price minimum order and fulfilment and are sorted newest first`() = testApplication {
        application { module(env()) }
        val bandung = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Penjual Bandung","email":"bdg@example.com","password":"password123","district":"Kota Bandung"}""")
        }
        assertEquals(HttpStatusCode.Created, bandung.status, bandung.bodyAsText())
        assertEquals("Bandung Raya", bandung.data().getValue("user").jsonObject.string("city"))
        val seller = bandung.data().string("token")
        val (stranger, _) = register("stranger@example.com")
        suspend fun create(body: String) = client.post("/api/v1/listings") {
            bearerAuth(seller); contentType(ContentType.Application.Json); setBody(body)
        }
        fun body(title: String, extra: String) =
            """{"categoryId":"00000000-0000-0000-0000-000000000004","title":"$title","description":"Potongan kayu non-B3","totalKg":5.00,"district":"Kota Bandung",$extra}"""

        val older = create(body("Kayu lama", "\"pricePerKg\":3000,\"minOrderKg\":1.00"))
        assertEquals(HttpStatusCode.Created, older.status, older.bodyAsText())
        assertEquals("3000", older.data().string("pricePerKg"))
        assertEquals("true", older.data().string("allowShip"))
        assertEquals("true", older.data().string("allowMeetup"))
        Thread.sleep(5)
        val newer = create(body("Kayu baru", "\"pricePerKg\":4500,\"minOrderKg\":2.50,\"allowShip\":false,\"allowMeetup\":true"))
        assertEquals(HttpStatusCode.Created, newer.status, newer.bodyAsText())
        assertEquals("false", newer.data().string("allowShip"))
        assertEquals("2.50".toBigDecimal(), newer.data().string("minOrderKg").toBigDecimal())

        listOf(
            "\"pricePerKg\":99,\"minOrderKg\":1.00",
            "\"pricePerKg\":1500.5,\"minOrderKg\":1.00",
            "\"pricePerKg\":3000,\"minOrderKg\":6.00",
            "\"pricePerKg\":3000,\"minOrderKg\":0",
            "\"pricePerKg\":3000,\"minOrderKg\":1.00,\"allowShip\":false,\"allowMeetup\":false",
            "\"minOrderKg\":1.00",
        ).forEach { extra ->
            val rejected = create(body("Tidak valid", extra))
            assertEquals(HttpStatusCode.BadRequest, rejected.status, "$extra -> ${rejected.bodyAsText()}")
        }
        val outside = create(body("Bekasi", "\"pricePerKg\":3000,\"minOrderKg\":1.00").replace("Kota Bandung", "Bekasi"))
        assertEquals(HttpStatusCode.BadRequest, outside.status)

        val titles = client.get("/api/v1/listings").data().getValue("items").jsonArray.map { it.jsonObject.string("title") }
        assertEquals(listOf("Kayu baru", "Kayu lama"), titles)

        val olderId = older.data().string("id")
        val foreign = client.patch("/api/v1/listings/$olderId") {
            bearerAuth(stranger); contentType(ContentType.Application.Json); setBody("""{"pricePerKg":100}""")
        }
        assertEquals(HttpStatusCode.Forbidden, foreign.status)
        val tooHighMinimum = client.patch("/api/v1/listings/$olderId") {
            bearerAuth(seller); contentType(ContentType.Application.Json); setBody("""{"totalKg":0.50}""")
        }
        assertEquals(HttpStatusCode.BadRequest, tooHighMinimum.status, tooHighMinimum.bodyAsText())
        val noFulfilment = client.patch("/api/v1/listings/$olderId") {
            bearerAuth(seller); contentType(ContentType.Application.Json); setBody("""{"allowShip":false,"allowMeetup":false}""")
        }
        assertEquals(HttpStatusCode.BadRequest, noFulfilment.status)
        val repriced = client.patch("/api/v1/listings/$olderId") {
            bearerAuth(seller); contentType(ContentType.Application.Json); setBody("""{"pricePerKg":3500,"allowShip":false}""")
        }
        assertEquals(HttpStatusCode.OK, repriced.status, repriced.bodyAsText())
        assertEquals("3500", repriced.data().string("pricePerKg"))
        assertEquals("false", repriced.data().string("allowShip"))
    }

    @Test fun `order quote prices from the database and validates the request`() = testApplication {
        application { module(env()) }
        val (seller, _) = register("seller@example.com")  // Jakarta Selatan
        val bandungBuyer = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Pembeli","email":"buyer@example.com","password":"password123","district":"Kota Bandung"}""")
        }.data().string("token")
        suspend fun listing(extra: String): String {
            val response = client.post("/api/v1/listings") {
                bearerAuth(seller); contentType(ContentType.Application.Json)
                setBody("""{"categoryId":"00000000-0000-0000-0000-000000000001","title":"Kain","description":"Non-B3","totalKg":10.00,"district":"Jakarta Selatan","pricePerKg":8000,"minOrderKg":2.00,$extra}""")
            }
            assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
            return response.data().string("id")
        }
        val both = listing("\"allowShip\":true,\"allowMeetup\":true")
        val meetupOnly = listing("\"allowShip\":false,\"allowMeetup\":true")
        suspend fun quote(token: String?, body: String) = client.post("/api/v1/orders/quote") {
            token?.let { bearerAuth(it) }; contentType(ContentType.Application.Json); setBody(body)
        }
        suspend fun errorCode(response: HttpResponse) = response.json().getValue("error").jsonObject.string("code")

        val tampered = quote(bandungBuyer, """{"listingId":"$both","kg":5,"method":"SHIP","pricePerKg":1,"total":1}""")
        assertEquals(HttpStatusCode.BadRequest, tampered.status, "client-supplied prices must be rejected")
        val shipped = quote(bandungBuyer, """{"listingId":"$both","kg":5,"method":"SHIP"}""")
        assertEquals(HttpStatusCode.OK, shipped.status, shipped.bodyAsText())
        val data = shipped.data()
        assertEquals("40000", data.string("subtotal"))
        assertEquals("2000", data.string("serviceFee"))
        assertEquals("55000", data.string("shippingFee"))
        assertEquals("97000", data.string("total"))
        assertEquals("CROSS_REGION", data.string("shippingRoute"))
        assertEquals("Kota Bandung", data.string("buyerDistrict"))

        val meetup = quote(bandungBuyer, """{"listingId":"$both","kg":2.5,"method":"meetup"}""").data()
        assertEquals("0", meetup.string("shippingFee"))
        assertEquals("22000", meetup.string("total"))
        assertNull(meetup["shippingRoute"])

        assertEquals("SELF_PURCHASE", errorCode(quote(seller, """{"listingId":"$both","kg":5,"method":"SHIP"}""")))
        assertEquals("BELOW_MIN_ORDER", errorCode(quote(bandungBuyer, """{"listingId":"$both","kg":1.99,"method":"SHIP"}""")))
        assertEquals("INSUFFICIENT_STOCK", errorCode(quote(bandungBuyer, """{"listingId":"$both","kg":10.01,"method":"SHIP"}""")))
        assertEquals("METHOD_NOT_ALLOWED_FOR_LISTING", errorCode(quote(bandungBuyer, """{"listingId":"$meetupOnly","kg":5,"method":"SHIP"}""")))
        assertEquals("VALIDATION_ERROR", errorCode(quote(bandungBuyer, """{"listingId":"$both","kg":5,"method":"COD"}""")))
        assertEquals("VALIDATION_ERROR", errorCode(quote(bandungBuyer, """{"listingId":"$both","kg":2.555,"method":"SHIP"}""")))
        assertEquals(HttpStatusCode.NotFound, quote(bandungBuyer, """{"listingId":"${UUID.randomUUID()}","kg":5,"method":"SHIP"}""").status)
        assertEquals(HttpStatusCode.Unauthorized, quote(null, """{"listingId":"$both","kg":5,"method":"SHIP"}""").status)

        client.delete("/api/v1/listings/$meetupOnly") { bearerAuth(seller) }
        assertEquals("LISTING_INACTIVE", errorCode(quote(bandungBuyer, """{"listingId":"$meetupOnly","kg":5,"method":"MEETUP"}""")))
        val stock = client.get("/api/v1/listings/$both").data().string("availableKg").toBigDecimal()
        assertEquals("10.00".toBigDecimal(), stock, "quoting must not reserve stock")
    }

    @Test fun `order endpoints create replay list read and cancel`() = testApplication {
        application { module(env()) }
        val (seller, _) = register("seller@example.com")
        val (buyer, _) = register("buyer@example.com")
        val (stranger, _) = register("stranger@example.com")
        val listingId = client.post("/api/v1/listings") {
            bearerAuth(seller); contentType(ContentType.Application.Json)
            setBody("""{"categoryId":"00000000-0000-0000-0000-000000000002","title":"Kardus","description":"Non-B3","totalKg":10.00,"district":"Jakarta Selatan","pricePerKg":2000,"minOrderKg":1.00}""")
        }.data().string("id")
        suspend fun order(token: String, key: String?, body: String) = client.post("/api/v1/orders") {
            bearerAuth(token); contentType(ContentType.Application.Json); key?.let { header("Idempotency-Key", it) }; setBody(body)
        }
        val body = """{"listingId":"$listingId","kg":3,"method":"SHIP","shipAddress":"Jl. Melati No. 5, Jakarta Selatan"}"""

        val created = order(buyer, "checkout-key-1", body)
        assertEquals(HttpStatusCode.Created, created.status, created.bodyAsText())
        val orderId = created.data().string("id")
        assertEquals("PENDING_PAYMENT", created.data().string("status"))
        assertEquals("SAME_DISTRICT", created.data().string("shippingRoute"))
        assertEquals("24000", created.data().string("total"))  // 6000 + 2000 fee + 16000 shipping
        val replay = order(buyer, "checkout-key-1", body)
        assertEquals(HttpStatusCode.OK, replay.status)
        assertEquals(orderId, replay.data().string("id"))
        assertEquals(HttpStatusCode.BadRequest, order(buyer, null, body).status)
        assertEquals(HttpStatusCode.BadRequest, order(buyer, "checkout-key-2", body.replace("}", ",\"total\":1}")).status)

        val buying = client.get("/api/v1/orders?view=buying") { bearerAuth(buyer) }.json().getValue("data").jsonArray
        assertEquals(orderId, buying.single().jsonObject.string("id"))
        val selling = client.get("/api/v1/orders?view=selling") { bearerAuth(seller) }.json().getValue("data").jsonArray
        assertEquals("Jl. Melati No. 5, Jakarta Selatan", selling.single().jsonObject.string("shipAddress"))
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/orders/$orderId") { bearerAuth(stranger) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/orders").status)

        val cancelled = client.post("/api/v1/orders/$orderId/cancel") { bearerAuth(buyer) }
        assertEquals("CANCELLED", cancelled.data().string("status"))
        assertEquals(HttpStatusCode.Conflict, client.post("/api/v1/orders/$orderId/cancel") { bearerAuth(buyer) }.status)
        assertEquals("10.00".toBigDecimal(), client.get("/api/v1/listings/$listingId").data().string("availableKg").toBigDecimal())
    }

    @Test fun `auth endpoints have IP rate limiting and CORS uses allowlist`() = testApplication {
        application { module(env()) }
        repeat(10) {
            val result = client.post("/api/v1/auth/login") { contentType(ContentType.Application.Json); setBody("{}") }
            assertEquals(HttpStatusCode.BadRequest, result.status)
        }
        val limited = client.post("/api/v1/auth/login") { contentType(ContentType.Application.Json); setBody("{}") }
        assertEquals(HttpStatusCode.TooManyRequests, limited.status)
        assertEquals("RATE_LIMITED", limited.json().getValue("error").jsonObject.string("code"))
        val allowed = client.get("/api/v1/categories") { header(HttpHeaders.Origin, "http://localhost:3000") }
        assertEquals("http://localhost:3000", allowed.headers[HttpHeaders.AccessControlAllowOrigin])
        val denied = client.get("/api/v1/categories") { header(HttpHeaders.Origin, "https://untrusted.example") }
        assertNull(denied.headers[HttpHeaders.AccessControlAllowOrigin])
    }
}
