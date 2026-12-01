package com.ecoloop.app.feature.payment

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentHelpersTest {
    @Test fun virtualAccountNumberIsSixteenDigitsGroupedByFour() {
        val number = virtualAccountNumber("cfb1907f-405f-42af-bef0-c8c647bdf255")
        assertEquals("8808 1907 4054 2086", number)
        assertEquals("8808 0000 0000 0000", virtualAccountNumber("abcdef"))
    }

    @Test fun countdownFormatsMinutesAndSecondsAndStopsAtZero() {
        assertEquals("30:00", formatCountdown(30 * 60 * 1000L))
        assertEquals("00:59", formatCountdown(59_999L))
        assertEquals("00:00", formatCountdown(-5_000L))
    }
}
