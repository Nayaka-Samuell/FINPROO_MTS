package com.ecoloop.app.data.remote

import com.ecoloop.app.data.remote.dto.AuthResponse
import com.ecoloop.app.data.remote.dto.CartDto
import com.ecoloop.app.data.remote.dto.CartItemPut
import com.ecoloop.app.data.remote.dto.CategoryDto
import com.ecoloop.app.data.remote.dto.CheckoutDto
import com.ecoloop.app.data.remote.dto.CheckoutQuoteDto
import com.ecoloop.app.data.remote.dto.CheckoutRequest
import com.ecoloop.app.data.remote.dto.CompleteRequest
import com.ecoloop.app.data.remote.dto.DataResponse
import com.ecoloop.app.data.remote.dto.HandoverRequest
import com.ecoloop.app.data.remote.dto.ImpactDto
import com.ecoloop.app.data.remote.dto.ListingCreateRequest
import com.ecoloop.app.data.remote.dto.ListingDto
import com.ecoloop.app.data.remote.dto.ListingPage
import com.ecoloop.app.data.remote.dto.LoginRequest
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.PayRequest
import com.ecoloop.app.data.remote.dto.PayResultDto
import com.ecoloop.app.data.remote.dto.RegisterRequest
import com.ecoloop.app.data.remote.dto.ReservationDto
import com.ecoloop.app.data.remote.dto.ReservationRequest
import com.ecoloop.app.data.remote.dto.TokenDto
import com.ecoloop.app.data.remote.dto.TransferDto
import com.ecoloop.app.data.remote.dto.User
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Kontrak REST `/api/v1` (lihat backend/README.md). */
interface EcoApi {

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): DataResponse<AuthResponse>

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): DataResponse<AuthResponse>

    @GET("me")
    suspend fun me(): DataResponse<User>

    @GET("categories")
    suspend fun categories(): DataResponse<List<CategoryDto>>

    @GET("listings")
    suspend fun listings(
        @Query("q") q: String? = null,
        @Query("categoryId") categoryId: String? = null,
        @Query("district") district: String? = null,
        @Query("limit") limit: Int = 50,
    ): DataResponse<ListingPage>

    @GET("listings/{id}")
    suspend fun listing(@Path("id") id: String): DataResponse<ListingDto>

    @POST("listings")
    suspend fun createListing(@Body body: ListingCreateRequest): DataResponse<ListingDto>

    @POST("reservations")
    suspend fun reserve(@Body body: ReservationRequest): DataResponse<ReservationDto>

    @GET("reservations")
    suspend fun reservations(@Query("view") view: String): DataResponse<List<ReservationDto>>

    @POST("reservations/{id}/approve")
    suspend fun approve(@Path("id") id: String): DataResponse<ReservationDto>

    @POST("reservations/{id}/reject")
    suspend fun reject(@Path("id") id: String): DataResponse<ReservationDto>

    @POST("reservations/{id}/cancel")
    suspend fun cancel(@Path("id") id: String): DataResponse<ReservationDto>

    @POST("reservations/{id}/handover-token")
    suspend fun handoverToken(@Path("id") id: String): DataResponse<TokenDto>

    @POST("reservations/{id}/complete")
    suspend fun complete(@Path("id") id: String, @Body body: CompleteRequest): DataResponse<TransferDto>

    @GET("cart")
    suspend fun cart(): DataResponse<CartDto>

    @PUT("cart/items/{listingId}")
    suspend fun putCartItem(@Path("listingId") listingId: String, @Body body: CartItemPut): DataResponse<CartDto>

    @DELETE("cart/items/{listingId}")
    suspend fun deleteCartItem(@Path("listingId") listingId: String): DataResponse<CartDto>

    @POST("checkouts/quote")
    suspend fun checkoutQuote(@Body body: CheckoutRequest): DataResponse<CheckoutQuoteDto>

    @POST("checkouts")
    suspend fun createCheckout(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: CheckoutRequest,
    ): DataResponse<CheckoutDto>

    @GET("checkouts/{id}")
    suspend fun checkout(@Path("id") id: String): DataResponse<CheckoutDto>

    @POST("checkouts/{id}/pay")
    suspend fun pay(@Path("id") id: String, @Body body: PayRequest): DataResponse<PayResultDto>

    @POST("checkouts/{id}/cancel")
    suspend fun cancelCheckout(@Path("id") id: String): DataResponse<CheckoutDto>

    @GET("orders")
    suspend fun orders(@Query("view") view: String): DataResponse<List<OrderDto>>

    @GET("orders/{id}")
    suspend fun order(@Path("id") id: String): DataResponse<OrderDto>

    @POST("orders/{id}/confirm")
    suspend fun confirmOrder(@Path("id") id: String): DataResponse<OrderDto>

    @POST("orders/{id}/reject")
    suspend fun rejectOrder(@Path("id") id: String): DataResponse<OrderDto>

    @POST("orders/{id}/cancel")
    suspend fun cancelOrder(@Path("id") id: String): DataResponse<OrderDto>

    @POST("orders/{id}/ship")
    suspend fun shipOrder(@Path("id") id: String): DataResponse<OrderDto>

    @POST("orders/{id}/receive")
    suspend fun receiveOrder(@Path("id") id: String): DataResponse<OrderDto>

    @POST("orders/{id}/handover-token")
    suspend fun orderHandoverToken(@Path("id") id: String): DataResponse<TokenDto>

    @POST("orders/{id}/handover")
    suspend fun completeHandover(@Path("id") id: String, @Body request: HandoverRequest): DataResponse<OrderDto>

    @GET("impact/me")
    suspend fun impact(): DataResponse<ImpactDto>
}
