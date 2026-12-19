package com.cleanhome.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.cleanhome.tv.watch.ContinueItem

val CARD_W = 200.dp
val CARD_H = 112.5.dp
private val CardShape = RoundedCornerShape(10.dp)
private val PROGRESS_RED = Color(0xFFFF3B30)

/** Continue watching card: poster art, source-app badge, progress bar; title and episode line underneath. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ContinueCard(item: ContinueItem, appLabel: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val art = rememberImg(item.artUri?.let { "art:$it" }) { ctx -> ImageCache.art(ctx, item.artUri!!) }
    val needFallback = item.artUri == null || (art != null && art.bitmap == null)
    val fallback = rememberImg(if (needFallback) "pkgvisual:${item.packageName}" else null) { ctx ->
        ImageCache.packageVisual(ctx, item.packageName)
    }
    val badge = rememberImg("icon:${item.packageName}") { ctx -> ImageCache.appIcon(ctx, item.packageName) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    Column(modifier.width(CARD_W)) {
        Card(
            onClick = onClick,
            modifier = Modifier.size(CARD_W, CARD_H),
            shape = CardDefaults.shape(CardShape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = focusBorder(CardShape),
            glow = focusGlow(),
            colors = CardDefaults.colors(containerColor = Palette.surfaceHigh),
            interactionSource = interaction,
        ) {
            Box(Modifier.fillMaxSize()) {
                val poster = art?.bitmap
                val fb = fallback?.bitmap
                when {
                    poster != null -> Image(poster, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    fb != null && fallback.isBanner -> Image(fb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Palette.surfaceHigh, Palette.surface)))) {
                        if (fb != null) Image(fb, null, modifier = Modifier.size(44.dp).align(Alignment.Center))
                    }
                }
                // Source-app logo, bottom-right, no plate behind it; a soft shadow keeps it readable on any poster.
                badge?.bitmap?.let {
                    Image(
                        it, contentDescription = appLabel,
                        modifier = Modifier.align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = if (item.progress != null) 10.dp else 8.dp)
                            .size(22.dp)
                            .shadow(4.dp, RoundedCornerShape(5.dp), clip = false, ambientColor = Color.Black, spotColor = Color.Black)
                            .clip(RoundedCornerShape(5.dp)),
                    )
                }
                item.progress?.let { p ->
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x59FFFFFF))) {
                        Box(Modifier.fillMaxWidth(p).height(3.dp).background(PROGRESS_RED, RoundedCornerShape(topEnd = 1.5.dp, bottomEnd = 1.5.dp)))
                    }
                }
                FocusSheen(focused)
            }
        }
        Text(
            item.title.ifBlank { appLabel },
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = if (focused) 13.dp else 8.dp, start = 2.dp),
        )
        Text(
            item.subtitle ?: appLabel,
            fontSize = 10.sp, color = Color.White.copy(alpha = 0.74f),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp),
        )
    }
}
