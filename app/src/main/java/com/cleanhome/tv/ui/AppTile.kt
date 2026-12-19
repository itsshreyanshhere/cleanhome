package com.cleanhome.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.cleanhome.tv.core.safely
import kotlinx.coroutines.android.awaitFrame
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cleanhome.tv.apps.AppEntry

val TileShape = RoundedCornerShape(9.dp)
val APP_TILE_W = 150.dp
val APP_TILE_H = 84.5.dp

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun focusBorder(shape: androidx.compose.ui.graphics.Shape = TileShape) = CardDefaults.border(
    focusedBorder = Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), shape = shape),
)

/** Apple TV style lift: soft white glow around the focused tile. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun focusGlow() = CardDefaults.glow(
    focusedGlow = androidx.tv.material3.Glow(elevationColor = Color.White.copy(alpha = 0.22f), elevation = 18.dp),
)

/**
 * A focused tile grows from its centre. When it's the first tile in a row that would eat into the left indent, so
 * the whole row slides right by half the growth: the tile's left edge stays lined up with the shelf title and the
 * gap to its neighbour stays the same as for any other focused tile.
 */
@Composable
fun Modifier.keepLeftEdge(active: Boolean, width: androidx.compose.ui.unit.Dp, scale: Float): Modifier {
    val shift by androidx.compose.animation.core.animateDpAsState(
        if (active) width * ((scale - 1f) / 2f) else 0.dp, label = "keepLeftEdge",
    )
    return this.graphicsLayer { translationX = shift.toPx() }
}

/** Diagonal sheen drawn over a focused tile. */
@Composable
fun FocusSheen(focused: Boolean) {
    if (focused) Box(
        Modifier.fillMaxSize().background(
            androidx.compose.ui.graphics.Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.26f), 0.4f to Color.Transparent,
                start = androidx.compose.ui.geometry.Offset.Zero,
                end = androidx.compose.ui.geometry.Offset(400f, 300f),
            ),
        ),
    )
}

/** App tile: the TV banner filling a 16:9 tile, or the launcher icon and label on a plain tile. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppTile(app: AppEntry, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val img = rememberImg("app:${app.key}") { ctx -> ImageCache.appVisual(ctx, app.component) }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.size(APP_TILE_W, APP_TILE_H),
        shape = CardDefaults.shape(TileShape),
        scale = CardDefaults.scale(focusedScale = 1.08f),
        border = focusBorder(),
        glow = focusGlow(),
        colors = CardDefaults.colors(containerColor = Color(0xD92A2D34)),
        interactionSource = interaction,
    ) {
        val bmp = img?.bitmap
        when {
            bmp != null && img.isBanner -> Image(bmp, contentDescription = app.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Column(
                Modifier.fillMaxSize().padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (bmp != null) Image(bmp, contentDescription = null, modifier = Modifier.size(34.dp))
                Text(
                    app.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                )
            }
        }
        FocusSheen(focused)
    }
}

/** Long-press menu for an app: App info, Hide from row. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppMenuDialog(label: String, onAppInfo: () -> Unit, onHide: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(Unit) {
            awaitFrame()
            safely("menu focus", Unit) { first.requestFocus() }
        }
        Column(
            Modifier.width(420.dp).background(Palette.surface, RoundedCornerShape(16.dp))
                .border(1.dp, Palette.surfaceHigh, RoundedCornerShape(16.dp)).padding(16.dp),
        ) {
            Text(label, style = MaterialTheme.typography.titleLarge, color = Palette.text, modifier = Modifier.padding(8.dp, 4.dp, 8.dp, 12.dp))
            ListItem(selected = false, onClick = onAppInfo, headlineContent = { Text("App info") }, modifier = Modifier.focusRequester(first))
            ListItem(selected = false, onClick = onHide, headlineContent = { Text("Hide from row") },
                supportingContent = { Text("Show it again from CleanHome options") })
        }
    }
}

@Composable
fun RowTitle(text: String, modifier: Modifier = Modifier) {
    Box(modifier.padding(start = 4.dp, bottom = 10.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.text)
    }
}
