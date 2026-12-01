package com.ecoloop.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Carpenter
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ecoloop.app.R
import com.ecoloop.app.ui.theme.CategoryBottleBg
import com.ecoloop.app.ui.theme.CategoryBottleFg
import com.ecoloop.app.ui.theme.CategoryCardboardBg
import com.ecoloop.app.ui.theme.CategoryCardboardFg
import com.ecoloop.app.ui.theme.CategoryFabricBg
import com.ecoloop.app.ui.theme.CategoryFabricFg
import com.ecoloop.app.ui.theme.CategoryWoodBg
import com.ecoloop.app.ui.theme.CategoryWoodFg
import com.ecoloop.app.ui.theme.EcoMint
import com.ecoloop.app.ui.theme.EcoPrimary

data class CategoryStyle(
    val icon: ImageVector,
    val background: Color,
    val foreground: Color,
    /** Bundled illustration photo, or null to show the icon art. */
    @DrawableRes val illustration: Int? = null,
)

enum class CategoryKind { FABRIC, CARDBOARD, BOTTLE, WOOD, OTHER }

/**
 * Matches the backend seed IDs (000...1 to 000...4) first, then name keywords,
 * so it keeps working if IDs change.
 */
fun categoryKind(categoryId: String?, categoryName: String?): CategoryKind {
    val key = "${categoryName.orEmpty()} ${categoryId.orEmpty()}".lowercase()
    return when {
        key.endsWith("0001") || "kain" in key || "perca" in key -> CategoryKind.FABRIC
        key.endsWith("0002") || "kardus" in key || "karton" in key -> CategoryKind.CARDBOARD
        key.endsWith("0003") || "botol" in key || "plastik" in key -> CategoryKind.BOTTLE
        key.endsWith("0004") || "kayu" in key -> CategoryKind.WOOD
        else -> CategoryKind.OTHER
    }
}

/** Illustration photos supplied by the team; plastic has none yet and keeps the icon art. */
@DrawableRes
fun illustrationFor(kind: CategoryKind): Int? = when (kind) {
    CategoryKind.FABRIC -> R.drawable.illustration_fabric
    CategoryKind.CARDBOARD -> R.drawable.illustration_cardboard
    CategoryKind.WOOD -> R.drawable.illustration_wood
    CategoryKind.BOTTLE, CategoryKind.OTHER -> null
}

fun categoryStyle(categoryId: String?, categoryName: String?): CategoryStyle {
    val kind = categoryKind(categoryId, categoryName)
    val illustration = illustrationFor(kind)
    return when (kind) {
        CategoryKind.FABRIC -> CategoryStyle(Icons.Filled.Checkroom, CategoryFabricBg, CategoryFabricFg, illustration)
        CategoryKind.CARDBOARD -> CategoryStyle(Icons.Filled.Inventory2, CategoryCardboardBg, CategoryCardboardFg, illustration)
        CategoryKind.BOTTLE -> CategoryStyle(Icons.Filled.LocalDrink, CategoryBottleBg, CategoryBottleFg, illustration)
        CategoryKind.WOOD -> CategoryStyle(Icons.Filled.Carpenter, CategoryWoodBg, CategoryWoodFg, illustration)
        CategoryKind.OTHER -> CategoryStyle(Icons.Filled.Recycling, EcoMint, EcoPrimary, illustration)
    }
}

/** Latar berwarna dengan ikon kategori di tengah, pengganti foto stok. */
@Composable
fun CategoryArt(
    categoryId: String?,
    categoryName: String?,
    modifier: Modifier = Modifier,
    iconSize: Dp = 48.dp,
) {
    val style = categoryStyle(categoryId, categoryName)
    Box(modifier.background(style.background), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(iconSize * 1.8f)
                .background(Color.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(style.icon, contentDescription = null, tint = style.foreground, modifier = Modifier.size(iconSize))
        }
    }
}

/** Ikon kategori kecil untuk chip. */
@Composable
fun CategoryIcon(categoryId: String?, categoryName: String?, modifier: Modifier = Modifier) {
    val style = categoryStyle(categoryId, categoryName)
    Icon(style.icon, contentDescription = null, tint = style.foreground, modifier = modifier.size(18.dp))
}

/**
 * Listing cover: the seller's photo when present, otherwise the category illustration.
 * The illustration sits underneath so it is also the fallback when the photo fails to load;
 * whenever it is visible it is labelled "Foto ilustrasi" so buyers do not mistake it for the item.
 */
@Composable
fun ListingCover(
    photoUrl: String?,
    categoryId: String?,
    categoryName: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    iconSize: Dp = 44.dp,
) {
    val illustration = categoryStyle(categoryId, categoryName).illustration
    var photoFailed by remember(photoUrl) { mutableStateOf(false) }
    Box(modifier) {
        if (illustration != null) {
            Image(
                painter = painterResource(illustration),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            CategoryArt(categoryId, categoryName, Modifier.matchParentSize(), iconSize)
        }
        if (photoUrl != null && !photoFailed) {
            AsyncImage(
                model = photoUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { photoFailed = true },
                modifier = Modifier.matchParentSize(),
            )
        } else if (illustration != null) {
            IllustrationLabel(Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
    }
}

@Composable
private fun IllustrationLabel(modifier: Modifier = Modifier) {
    // Dark translucent scrim keeps the label readable on light photos.
    Surface(shape = MaterialTheme.shapes.small, color = Color.Black.copy(alpha = 0.6f), modifier = modifier) {
        Text(
            "Foto ilustrasi",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
