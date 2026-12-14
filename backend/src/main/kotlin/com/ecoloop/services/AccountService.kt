package com.ecoloop.services

import com.ecoloop.dtos.BalanceDto
import com.ecoloop.dtos.ImpactDto
import com.ecoloop.repositories.EcoRepository
import com.ecoloop.repositories.balanceOf
import com.ecoloop.repositories.impactOf
import java.util.UUID

/** Per-user summaries computed from orders and the ledger; always the caller's own data. */
class AccountService(private val repository: EcoRepository) {
    suspend fun impact(user: UUID): ImpactDto = repository.transaction { impactOf(user) }

    suspend fun balance(user: UUID): BalanceDto = repository.transaction { balanceOf(user, BALANCE_ORDERS) }

    private companion object {
        const val BALANCE_ORDERS = 50
    }
}
