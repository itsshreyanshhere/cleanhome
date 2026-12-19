package com.cleanhome.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.cleanhome.tv.system.Inputs
import com.cleanhome.tv.system.TvInputItem

private val ChipShape = RoundedCornerShape(11.dp)
private val CONNECTED_GREEN = Color(0xFF4ADE80)

/** An input in the Inputs shelf: name and connection state; dimmed when nothing is plugged in. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun InputChip(item: TvInputItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val dim = !item.isTuner && !item.connected
    Surface(
        onClick = onClick,
        modifier = modifier.size(131.dp, 56.dp),
        shape = ClickableSurfaceDefaults.shape(ChipShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)), shape = ChipShape),
            focusedBorder = Border(BorderStroke(0.dp, Color.Transparent), shape = ChipShape),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.10f), contentColor = Color.White,
            focusedContainerColor = Color.White, focusedContentColor = Color(0xFF111111),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(Color.Black.copy(alpha = 0.4f), 12.dp)),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 13.dp, vertical = 9.dp)) {
            Text(item.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(if (dim) 0.55f else 1f))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp).alpha(if (dim) 0.5f else 0.78f)) {
                if (item.connected && !item.isTuner) {
                    Box(Modifier.size(5.5.dp).background(CONNECTED_GREEN, CircleShape))
                    Spacer(Modifier.width(4.dp))
                }
                Text(Inputs.stateLabel(item), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
