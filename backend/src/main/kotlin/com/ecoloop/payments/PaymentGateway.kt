package com.ecoloop.payments

import java.security.SecureRandom

enum class PaymentMethod { QRIS, VA, EWALLET }

/** What the payer asked the simulator to do; a real gateway ignores it. */
enum class SimulatedOutcome { SUCCESS, FAILED }

data class ChargeResult(val succeeded: Boolean, val reference: String)

/**
 * Charges money for a checkout. EcoLoop only ships [SimulatedPaymentGateway] (ADR-018);
 * a real provider can implement this without changing the checkout flow.
 */
interface PaymentGateway {
    fun charge(checkoutId: String, amount: Long, method: PaymentMethod, outcome: SimulatedOutcome): ChargeResult

    /** Returns money of one order to the buyer; returns the refund reference. */
    fun refund(orderId: String, amount: Long): String
}

/** No money moves: the payer picks the outcome during the demo. */
class SimulatedPaymentGateway(private val random: SecureRandom = SecureRandom()) : PaymentGateway {
    override fun charge(checkoutId: String, amount: Long, method: PaymentMethod, outcome: SimulatedOutcome): ChargeResult =
        ChargeResult(succeeded = outcome == SimulatedOutcome.SUCCESS, reference = "SIM-${method.name}-${randomSuffix()}")

    override fun refund(orderId: String, amount: Long): String = "SIM-RFD-${randomSuffix()}"

    private fun randomSuffix(): String = buildString {
        repeat(SUFFIX_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
    }

    private companion object {
        const val SUFFIX_LENGTH = 10
        const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }
}
