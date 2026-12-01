package com.ecoloop.app.ui

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val IndonesianLocale: Locale = Locale.forLanguageTag("id-ID")
private val KgFormat = DecimalFormat("#,##0.##", DecimalFormatSymbols(IndonesianLocale))
private val DateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", IndonesianLocale)
private val TimeFormat = DateTimeFormatter.ofPattern("d MMM, HH:mm", IndonesianLocale)

private val RupiahFormat = DecimalFormat("#,##0", DecimalFormatSymbols(IndonesianLocale))

/** 28500 -> "Rp28.500" */
fun formatRupiah(value: Long): String = "Rp${RupiahFormat.format(value)}"

/** 12.5 -> "12,5 kg" */
fun formatKg(value: Double): String = "${KgFormat.format(value)} kg"

fun formatDate(iso: String?): String = runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(DateFormat)
}.getOrDefault("-")

/** Hasil validasi input berat dari pengguna. */
data class WeightCheck(val value: BigDecimal?, val error: String?)

private val MaxWeight = BigDecimal("99999999.99")

/**
 * Validasi berat: wajib > 0, maksimal 2 desimal, menerima koma sebagai desimal,
 * dan (opsional) tidak melebihi [maxKg].
 */
fun validateWeight(raw: String, maxKg: Double? = null): WeightCheck {
    val normalized = raw.trim().replace(',', '.')
    if (normalized.isEmpty()) return WeightCheck(null, "Berat wajib diisi")
    val value = normalized.toBigDecimalOrNull()
        ?: return WeightCheck(null, "Gunakan angka, contoh 2,5")
    return when {
        value.signum() <= 0 -> WeightCheck(null, "Berat harus lebih dari 0")
        value.stripTrailingZeros().scale() > 2 -> WeightCheck(null, "Maksimal 2 angka di belakang koma")
        value > MaxWeight -> WeightCheck(null, "Berat terlalu besar")
        maxKg != null && value > BigDecimal.valueOf(maxKg) ->
            WeightCheck(null, "Melebihi stok tersedia (${formatKg(maxKg)})")
        else -> WeightCheck(value.setScale(2, java.math.RoundingMode.UNNECESSARY), null)
    }
}

/** ISO instant -> "1 Des, 14:30" in the device time zone. */
fun formatDateTime(iso: String?): String = runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(TimeFormat)
}.getOrDefault("-")

/** Weight for an input field: 2.0 -> "2", 2.5 -> "2,5". */
fun kgInput(value: Double): String =
    BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('.', ',')

/** Result of validating a price typed by the user. */
data class PriceCheck(val value: Long?, val error: String?)

const val MIN_PRICE_PER_KG = 100L
const val MAX_PRICE_PER_KG = 10_000_000L

/**
 * Validates a whole-Rupiah price. Dots and spaces are treated as thousand separators
 * ("28.500" -> 28500); decimals are rejected. Range must match the backend.
 */
fun validatePrice(raw: String): PriceCheck {
    val digits = raw.trim().replace(".", "").replace(" ", "")
    if (digits.isEmpty()) return PriceCheck(null, "Harga wajib diisi")
    if (!digits.all(Char::isDigit)) return PriceCheck(null, "Gunakan angka bulat, contoh 8000")
    val value = digits.toLongOrNull()
    return when {
        value == null || value > MAX_PRICE_PER_KG -> PriceCheck(null, "Harga maksimal ${formatRupiah(MAX_PRICE_PER_KG)}")
        value < MIN_PRICE_PER_KG -> PriceCheck(null, "Harga minimal ${formatRupiah(MIN_PRICE_PER_KG)}")
        else -> PriceCheck(value, null)
    }
}

/** Minimum order: same rules as a weight, and not above [totalKg] when it is known. */
fun validateMinOrder(raw: String, totalKg: BigDecimal?): WeightCheck {
    if (raw.isBlank()) return WeightCheck(null, "Minimal order wajib diisi")
    val check = validateWeight(raw)
    val value = check.value ?: return check
    return if (totalKg != null && value > totalKg) WeightCheck(null, "Tidak boleh melebihi total berat") else check
}
