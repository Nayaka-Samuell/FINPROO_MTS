package com.ecoloop.app.data.repository

import com.ecoloop.app.data.remote.EcoApi
import com.ecoloop.app.data.remote.dto.CartDto
import com.ecoloop.app.data.remote.dto.CartItemPut
import com.ecoloop.app.data.remote.dto.CheckoutDto
import com.ecoloop.app.data.remote.dto.CheckoutQuoteDto
import com.ecoloop.app.data.remote.dto.CheckoutRequest
import com.ecoloop.app.data.remote.dto.HandoverItem
import com.ecoloop.app.data.remote.dto.HandoverRequest
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.PayRequest
import com.ecoloop.app.data.remote.dto.PayResultDto
import com.ecoloop.app.data.remote.dto.TokenDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.math.BigDecimal

/** Server-side cart; [itemCount] backs the badge on the cart icon. */
class CartRepository(private val api: EcoApi) {
    private val _itemCount = MutableStateFlow(0)
    val itemCount: StateFlow<Int> = _itemCount.asStateFlow()

    suspend fun cart(): CartDto = api.cart().data.also(::track)

    suspend fun put(listingId: String, kg: BigDecimal): CartDto = api.putCartItem(listingId, CartItemPut(kg)).data.also(::track)

    suspend fun remove(listingId: String): CartDto = api.deleteCartItem(listingId).data.also(::track)

    /** Called after a checkout removed the bought items on the server. */
    suspend fun refresh() {
        cart()
    }

    private fun track(cart: CartDto) {
        _itemCount.value = cart.itemCount
    }
}

/** A line the buyer is about to check out, with what the checkout screen needs to show it. */
data class DraftLine(
    val listingId: String,
    val title: String,
    val sellerId: String,
    val sellerName: String,
    val kg: BigDecimal,
    val allowShip: Boolean,
    val allowMeetup: Boolean,
)

class CheckoutRepository(
    private val api: EcoApi,
    private val changes: DataChanges,
    private val cart: CartRepository,
) {
    /** Lines handed from the cart or "Beli sekarang" to the checkout screen. */
    var draft: List<DraftLine> = emptyList()

    suspend fun quote(request: CheckoutRequest): CheckoutQuoteDto = api.checkoutQuote(request).data

    /** [idempotencyKey] must stay the same for retries of one checkout so it is created once. */
    suspend fun create(idempotencyKey: String, request: CheckoutRequest): CheckoutDto =
        api.createCheckout(idempotencyKey, request).data.also {
            draft = emptyList()
            changes.notifyChanged()
            // The checkout succeeded; a failed badge refresh must not turn it into an error.
            try {
                cart.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (ignored: Exception) {
                // Badge stays stale until the next cart load.
            }
        }

    suspend fun cancel(id: String): CheckoutDto = api.cancelCheckout(id).data.also { changes.notifyChanged() }

    suspend fun orders(selling: Boolean): List<OrderDto> = api.orders(if (selling) "selling" else "buying").data

    suspend fun order(id: String): OrderDto = api.order(id).data

    suspend fun confirmOrder(id: String): OrderDto = api.confirmOrder(id).data.also { changes.notifyChanged() }

    /** Seller declines a paid order; the buyer gets a full simulated refund. */
    suspend fun rejectOrder(id: String): OrderDto = api.rejectOrder(id).data.also { changes.notifyChanged() }

    /** Cancels a paid order (buyer before confirmation, seller until fulfilment) with a full refund. */
    suspend fun cancelOrder(id: String): OrderDto = api.cancelOrder(id).data.also { changes.notifyChanged() }

    /** Seller hands the parcel to the simulated courier. */
    suspend fun shipOrder(id: String): OrderDto = api.shipOrder(id).data.also { changes.notifyChanged() }

    /** Buyer confirms the parcel arrived; the seller's money is released. */
    suspend fun receiveOrder(id: String): OrderDto = api.receiveOrder(id).data.also { changes.notifyChanged() }

    /** Buyer: a fresh one-time QR token for a meetup; any earlier token stops working. */
    suspend fun handoverToken(id: String): TokenDto = api.orderHandoverToken(id).data

    /** Seller: completes a meetup with the scanned token and the weighed kg per item. */
    suspend fun completeHandover(id: String, token: String, items: List<HandoverItem>): OrderDto =
        api.completeHandover(id, HandoverRequest(token, items)).data.also { changes.notifyChanged() }

    suspend fun checkout(id: String): CheckoutDto = api.checkout(id).data

    /** Simulated payment of the whole checkout; [outcome] is SUCCESS or FAILED. */
    suspend fun pay(checkoutId: String, method: String, outcome: String): PayResultDto =
        api.pay(checkoutId, PayRequest(method, outcome)).data.also { changes.notifyChanged() }
}
