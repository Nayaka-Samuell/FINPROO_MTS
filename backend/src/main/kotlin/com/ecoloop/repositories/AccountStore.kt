package com.ecoloop.repositories

import com.ecoloop.dtos.BalanceDto
import com.ecoloop.dtos.BalanceOrderDto
import com.ecoloop.dtos.ImpactDto
import com.ecoloop.models.LedgerEntries
import com.ecoloop.models.OrderItems
import com.ecoloop.models.Orders
import com.ecoloop.models.Users
import org.jetbrains.exposed.sql.Coalesce
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.sum
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

private val ZERO_KG: BigDecimal = BigDecimal.ZERO.setScale(2)

/** Kg in the user's COMPLETED orders; meetups count the weighed kg, shipped orders the ordered kg. */
fun Store.impactOf(user: UUID): ImpactDto {
    val kg = Coalesce(OrderItems.actualKg, OrderItems.kg).sum()
    fun kgWhere(party: Op<Boolean>): BigDecimal =
        (Orders innerJoin OrderItems).select(kg).where { (Orders.status eq "COMPLETED") and party }.single()[kg]
            ?.setScale(2, RoundingMode.UNNECESSARY) ?: ZERO_KG
    val sold = kgWhere(Orders.sellerId eq user)
    val bought = kgWhere(Orders.buyerId eq user)
    val completed = Orders.selectAll()
        .where { (Orders.status eq "COMPLETED") and ((Orders.sellerId eq user) or (Orders.buyerId eq user)) }
        .count()
    return ImpactDto(sold + bought, completed, sold, bought)
}

/** The seller's held and available money from the ledger, plus the latest orders behind it. */
fun Store.balanceOf(user: UUID, limit: Int): BalanceDto {
    val rows = LedgerEntries.selectAll()
        .where { (LedgerEntries.userId eq user) and (LedgerEntries.account inList SELLER_ACCOUNTS) }
        .map { Triple(it[LedgerEntries.orderId].value, it[LedgerEntries.account], it[LedgerEntries.amount]) to it[LedgerEntries.createdAt] }
    fun total(account: String) = rows.filter { it.first.second == account }.sumOf { it.first.third }

    val latest = rows.groupBy { it.first.first }
        .mapValues { (_, entries) -> entries.maxOf { it.second } }
        .entries.sortedByDescending { it.value }.take(limit)
    val ids = latest.map { it.key }
    val info = Orders.join(Users, JoinType.INNER, Orders.buyerId, Users.id)
        .select(Orders.id, Orders.method, Orders.status, Orders.subtotal, Users.name)
        .where { Orders.id inList ids }
        .associateBy { it[Orders.id].value }
    val titles = OrderItems.select(OrderItems.orderId, OrderItems.title).where { OrderItems.orderId inList ids }
        .groupBy({ it[OrderItems.orderId].value }, { it[OrderItems.title] })

    val orders = latest.mapNotNull { (id, lastAt) ->
        val order = info[id] ?: return@mapNotNull null
        val entries = rows.filter { it.first.first == id }
        fun sum(account: String) = entries.filter { it.first.second == account }.sumOf { it.first.third }
        val names = titles[id].orEmpty().sorted()
        BalanceOrderDto(
            orderId = id.toString(),
            title = names.firstOrNull()?.let { if (names.size > 1) "$it +${names.size - 1} lainnya" else it } ?: "Pesanan",
            buyerName = order[Users.name],
            method = order[Orders.method],
            status = order[Orders.status],
            subtotal = order[Orders.subtotal],
            held = sum("SELLER_HELD"),
            released = sum("SELLER_AVAILABLE"),
            refunded = refundedAmount(id),
            updatedAt = Instant.ofEpochMilli(lastAt).toString(),
        )
    }
    return BalanceDto(total("SELLER_HELD"), total("SELLER_AVAILABLE"), orders)
}

private val SELLER_ACCOUNTS = listOf("SELLER_HELD", "SELLER_AVAILABLE")
