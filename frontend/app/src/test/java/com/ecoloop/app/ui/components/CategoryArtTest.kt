package com.ecoloop.app.ui.components

import com.ecoloop.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryArtTest {
    @Test fun categoryKindMatchesSeedIdsAndNameKeywords() {
        assertEquals(CategoryKind.FABRIC, categoryKind("00000000-0000-0000-0000-000000000001", null))
        assertEquals(CategoryKind.CARDBOARD, categoryKind(null, "Kardus Bersih"))
        assertEquals(CategoryKind.BOTTLE, categoryKind("x", "Botol Plastik"))
        assertEquals(CategoryKind.WOOD, categoryKind(null, "Potongan Kayu"))
        assertEquals(CategoryKind.OTHER, categoryKind("abc", "Logam"))
        assertEquals(CategoryKind.OTHER, categoryKind(null, null))
    }

    @Test fun illustrationsExistForFabricCardboardAndWoodOnly() {
        assertEquals(R.drawable.illustration_fabric, illustrationFor(CategoryKind.FABRIC))
        assertEquals(R.drawable.illustration_cardboard, illustrationFor(CategoryKind.CARDBOARD))
        assertEquals(R.drawable.illustration_wood, illustrationFor(CategoryKind.WOOD))
        assertNull(illustrationFor(CategoryKind.BOTTLE))
        assertNull(illustrationFor(CategoryKind.OTHER))
    }
}
