package com.ecoloop.routes

import com.ecoloop.dtos.*
import com.ecoloop.services.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.util.UUID

private fun ApplicationCall.userId(): UUID = uuid(principal<JWTPrincipal>()!!.payload.subject)
private fun ApplicationCall.resourceId(): UUID = uuid(parameters["id"] ?: invalid("ID wajib diisi"))

fun Application.configureRoutes(
    auth: AuthService,
    catalog: CatalogService,
    cart: CartService,
    checkouts: CheckoutService,
    fulfilment: FulfilmentService,
    shipping: ShippingService,
    handover: HandoverService,
    account: AccountService,
) {
    routing {
        route("/api/v1") {
            rateLimit(RateLimitName("auth")) {
                route("/auth") {
                    post("/register") { call.respond(HttpStatusCode.Created, DataResponse(auth.register(call.receive<RegisterRequest>()))) }
                    post("/login") { call.respond(DataResponse(auth.login(call.receive<LoginRequest>()))) }
                }
            }
            get("/categories") { call.respond(DataResponse(catalog.categories())) }
            get("/listings") {
                val query = call.request.queryParameters
                call.respond(DataResponse(catalog.browse(query["categoryId"], query["district"], query["q"], query["page"], query["limit"])))
            }
            get("/listings/{id}") { call.respond(DataResponse(catalog.detail(call.resourceId()))) }
            authenticate("jwt") {
                get("/me") { call.respond(DataResponse(auth.me(call.userId()))) }
                get("/me/balance") { call.respond(DataResponse(account.balance(call.userId()))) }
                patch("/me") { call.respond(DataResponse(auth.patch(call.userId(), call.receive<ProfilePatch>()))) }
                post("/listings") { call.respond(HttpStatusCode.Created, DataResponse(catalog.create(call.userId(), call.receive<ListingCreate>()))) }
                patch("/listings/{id}") { call.respond(DataResponse(catalog.patch(call.userId(), call.resourceId(), call.receive<ListingPatch>()))) }
                delete("/listings/{id}") { call.respond(DataResponse(catalog.delete(call.userId(), call.resourceId()))) }
                get("/cart") { call.respond(DataResponse(cart.get(call.userId()))) }
                put("/cart/items/{id}") { call.respond(DataResponse(cart.put(call.userId(), call.resourceId(), call.receive<CartItemPut>().kg))) }
                delete("/cart/items/{id}") { call.respond(DataResponse(cart.remove(call.userId(), call.resourceId()))) }
                post("/checkouts/quote") { call.respond(DataResponse(checkouts.quote(call.userId(), call.receive<CheckoutRequest>()))) }
                post("/checkouts") {
                    val result = checkouts.create(call.userId(), call.receive<CheckoutRequest>(), call.request.headers["Idempotency-Key"])
                    call.respond(if (result.created) HttpStatusCode.Created else HttpStatusCode.OK, DataResponse(result.checkout))
                }
                get("/checkouts/{id}") { call.respond(DataResponse(checkouts.get(call.userId(), call.resourceId()))) }
                post("/checkouts/{id}/pay") { call.respond(DataResponse(checkouts.pay(call.userId(), call.resourceId(), call.receive<PayRequest>()))) }
                post("/checkouts/{id}/cancel") { call.respond(DataResponse(checkouts.cancel(call.userId(), call.resourceId()))) }
                get("/orders") { call.respond(DataResponse(checkouts.orders(call.userId(), call.request.queryParameters["view"]))) }
                post("/orders/{id}/confirm") { call.respond(DataResponse(fulfilment.confirm(call.userId(), call.resourceId()))) }
                post("/orders/{id}/reject") { call.respond(DataResponse(fulfilment.reject(call.userId(), call.resourceId()))) }
                post("/orders/{id}/cancel") { call.respond(DataResponse(fulfilment.cancel(call.userId(), call.resourceId()))) }
                post("/orders/{id}/ship") { call.respond(DataResponse(shipping.ship(call.userId(), call.resourceId()))) }
                post("/orders/{id}/receive") { call.respond(DataResponse(shipping.receive(call.userId(), call.resourceId()))) }
                post("/orders/{id}/handover-token") { call.respond(DataResponse(handover.token(call.userId(), call.resourceId()))) }
                post("/orders/{id}/handover") { call.respond(DataResponse(handover.complete(call.userId(), call.resourceId(), call.receive<HandoverRequest>()))) }
                get("/orders/{id}") { call.respond(DataResponse(checkouts.order(call.userId(), call.resourceId()))) }
                get("/impact/me") { call.respond(DataResponse(account.impact(call.userId()))) }
            }
        }
    }
}
