package com.ecoloop

import com.ecoloop.payments.SimulatedPaymentGateway
import com.ecoloop.plugins.*
import com.ecoloop.repositories.ExposedEcoRepository
import com.ecoloop.routes.configureRoutes
import com.ecoloop.services.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port, host = "0.0.0.0") { module() }.start(wait = true)
}
fun Application.module(env: Map<String, String> = System.getenv()) {
    val jwt = JwtConfig(env)
    val database = DatabaseFactory.connect(env)
    monitor.subscribe(ApplicationStopped) { database.close() }
    val repository = ExposedEcoRepository(database.database)
    configureHttp(jwt, repository, env)
    val gateway = SimulatedPaymentGateway()
    val checkouts = CheckoutService(repository, gateway)
    val fulfilment = FulfilmentService(repository, gateway)
    val stageMs = env["COURIER_STAGE_SECONDS"]?.toLongOrNull()?.takeIf { it > 0 }?.times(1000) ?: ShippingService.DEFAULT_STAGE_MS
    val shipping = ShippingService(repository, stageMs)
    configureRoutes(
        AuthService(repository, jwt), CatalogService(repository), ReservationService(repository),
        CartService(repository), checkouts, fulfilment, shipping, HandoverService(repository, gateway),
    )
    if (env["SCHEDULER"] != "off") startScheduler(checkouts, fulfilment, shipping)
}

/**
 * Enforces payment, confirmation, fulfilment and delivery deadlines and moves simulated couriers
 * every 30 seconds (ADR-015). Each run is
 * idempotent, so restarts and overlapping runs are safe. Cancelled with the application.
 */
private fun Application.startScheduler(checkouts: CheckoutService, fulfilment: FulfilmentService, shipping: ShippingService) {
    launch {
        while (isActive) {
            delay(SCHEDULER_INTERVAL_MS)
            try {
                checkouts.expireOverdue()
                fulfilment.cancelOverdue()
                shipping.advanceCouriers()
                shipping.completeStaleDeliveries()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Log the type only: messages may carry SQL details.
                log.error("Scheduler run failed: {}", e.javaClass.simpleName)
            }
        }
    }
}

private const val SCHEDULER_INTERVAL_MS = 30_000L
