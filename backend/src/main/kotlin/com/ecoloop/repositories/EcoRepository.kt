package com.ecoloop.repositories

import com.ecoloop.dtos.*
import com.ecoloop.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

interface EcoRepository {
    suspend fun <T> transaction(block: Store.() -> T): T
}
class ExposedEcoRepository(private val database: Database) : EcoRepository {
    override suspend fun <T> transaction(block: Store.() -> T): T = withContext(Dispatchers.IO) {
        transaction(database) { maxAttempts = 1; Store().block() }
    }
}
data class UserRecord(val profile: UserDto, val passwordHash: String)
data class TokenRecord(val hash: String, val expiresAt: Long, val usedAt: Long?)
private fun Long.iso() = Instant.ofEpochMilli(this).toString()

/** All methods run inside the repository transaction; locks are held until commit. */
class Store {
    fun user(id: UUID): UserRecord? = Users.selectAll().where { Users.id eq id }.singleOrNull()?.let(::userRecord)
    fun userByEmail(email: String): UserRecord? = Users.selectAll().where { Users.email eq email }.singleOrNull()?.let(::userRecord)
    private fun userRecord(row: ResultRow) = UserRecord(UserDto(row[Users.id].value.toString(), row[Users.name], row[Users.email], row[Users.city], row[Users.district], row[Users.createdAt].iso()), row[Users.passwordHash])
    fun insertUser(name: String, email: String, passwordHash: String, city: String, district: String): UserDto {
        val id = Users.insertAndGetId {
            it[Users.name] = name; it[Users.email] = email; it[Users.passwordHash] = passwordHash
            it[Users.city] = city; it[Users.district] = district; it[createdAt] = System.currentTimeMillis()
        }.value
        return user(id)!!.profile
    }
    fun updateProfile(id: UUID, patch: ProfilePatch): UserDto {
        Users.update({ Users.id eq id }) {
            patch.name?.let { v -> it[name] = v }; patch.city?.let { v -> it[city] = v }; patch.district?.let { v -> it[district] = v }
        }
        return user(id)!!.profile
    }
    fun categories() = Categories.selectAll().orderBy(Categories.name).map { CategoryDto(it[Categories.id].value.toString(), it[Categories.name], it[Categories.unit]) }
    fun categoryExists(id: UUID) = Categories.selectAll().where { Categories.id eq id }.count() > 0
    private val listingSupplier = Users.alias("listing_supplier")
    private fun listingProjection() = (Listings innerJoin Categories)
        .join(listingSupplier, JoinType.INNER, Listings.supplierId, listingSupplier[Users.id])
        .select(Listings.columns + Categories.name + listingSupplier[Users.name])
    fun listing(id: UUID, lock: Boolean = false): ListingDto? {
        // Lock only inventory, not the shared category row joined by the projection.
        if (lock && Listings.select(Listings.id).where { Listings.id eq id }.forUpdate().singleOrNull() == null) return null
        return listingProjection().where { Listings.id eq id }.singleOrNull()?.let(::listingDto)
    }
    private fun listingDto(row: ResultRow) = ListingDto(
        row[Listings.id].value.toString(), row[Listings.supplierId].value.toString(), row[Listings.categoryId].value.toString(),
        row[Listings.title], row[Listings.description], row[Listings.totalKg], row[Listings.availableKg], row[Listings.district], row[Listings.status],
        ListingPhotos.selectAll().where { ListingPhotos.listingId eq row[Listings.id] }.orderBy(ListingPhotos.sortOrder).map { it[ListingPhotos.imageUrl] },
        pricePerKg = row[Listings.pricePerKg],
        minOrderKg = row[Listings.minOrderKg],
        allowShip = row[Listings.allowShip],
        allowMeetup = row[Listings.allowMeetup],
        createdAt = row[Listings.createdAt].iso(),
        categoryName = row[Categories.name],
        supplierName = row[listingSupplier[Users.name]]
    )
    fun listings(categoryId: UUID?, district: String?, q: String?, page: Int, limit: Int): ListingPage {
        val query = listingProjection().where { Listings.status eq "ACTIVE" }
        categoryId?.let { value -> query.andWhere { Listings.categoryId eq value } }
        district?.let { value -> query.andWhere { Listings.district eq value } }
        q?.let { value ->
            val escaped = value.lowercase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            query.andWhere { (Listings.title.lowerCase() like "%$escaped%") or (Listings.description.lowerCase() like "%$escaped%") }
        }
        val total = query.count()
        return ListingPage(query.orderBy(Listings.createdAt to SortOrder.DESC, Listings.id to SortOrder.ASC).limit(limit).offset((page.toLong() - 1) * limit).map(::listingDto), page, limit, total)
    }
    fun insertListing(supplier: UUID, request: ListingCreate): ListingDto {
        val id = Listings.insertAndGetId {
            it[supplierId] = supplier; it[categoryId] = UUID.fromString(request.categoryId)
            it[title] = request.title; it[description] = request.description; it[totalKg] = request.totalKg; it[availableKg] = request.totalKg
            it[district] = request.district; it[status] = "ACTIVE"
            it[pricePerKg] = request.pricePerKg; it[minOrderKg] = request.minOrderKg
            it[allowShip] = request.allowShip; it[allowMeetup] = request.allowMeetup; it[createdAt] = System.currentTimeMillis()
        }.value
        replacePhotos(id, request.photos)
        return listing(id)!!
    }
    fun updateListing(id: UUID, patch: ListingPatch, available: BigDecimal): ListingDto {
        Listings.update({ Listings.id eq id }) {
            patch.categoryId?.let { v -> it[categoryId] = UUID.fromString(v) }; patch.title?.let { v -> it[title] = v }
            patch.description?.let { v -> it[description] = v }; patch.totalKg?.let { v -> it[totalKg] = v }
            patch.district?.let { v -> it[district] = v }; patch.status?.let { v -> it[status] = v }
            patch.pricePerKg?.let { v -> it[pricePerKg] = v }; patch.minOrderKg?.let { v -> it[minOrderKg] = v }
            patch.allowShip?.let { v -> it[allowShip] = v }; patch.allowMeetup?.let { v -> it[allowMeetup] = v }
            it[availableKg] = available
        }
        patch.photos?.let { replacePhotos(id, it) }
        return listing(id)!!
    }
    private fun replacePhotos(id: UUID, urls: List<String>) {
        ListingPhotos.deleteWhere { listingId eq id }
        urls.forEachIndexed { index, url -> ListingPhotos.insert { it[listingId] = id; it[imageUrl] = url; it[sortOrder] = index } }
    }
    fun stock(id: UUID, available: BigDecimal) { Listings.update({ Listings.id eq id }) { it[availableKg] = available } }
}
