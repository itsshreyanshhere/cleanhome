package com.cleanhome.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cleanhome.tv.apps.OrderMode
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.overlay.OverlayBridge
import com.cleanhome.tv.overlay.OverlayLogic
import com.cleanhome.tv.overlay.OverlayMode
import com.cleanhome.tv.overlay.OverlayPrefs
import com.cleanhome.tv.overlay.OverlaySettings
import com.cleanhome.tv.overlay.OverlaySize
import com.cleanhome.tv.overlay.OverlayStatus
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.platform.LocalContext

/** CleanHome's own options, reached from the gear next to the clock. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun OptionsScreen(
    overlay: OverlayPrefs,
    orderMode: OrderMode,
    hidden: List<Pair<String, String>>,
    onOrderMode: (OrderMode) -> Unit,
    onUnhide: (String) -> Unit,
    onDiagnostics: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Palette.background).padding(horizontal = 96.dp),
        contentPadding = PaddingValues(vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item { Text("CleanHome options", style = MaterialTheme.typography.headlineMedium, color = Palette.text, modifier = Modifier.padding(bottom = 16.dp)) }
        item { SectionTitle("Apps row order") }
        item {
            ListItem(
                selected = orderMode == OrderMode.LAST_OPENED,
                onClick = { onOrderMode(OrderMode.LAST_OPENED) },
                headlineContent = { Text("Last opened") },
                supportingContent = { Text("Most recently opened first (default)") },
                modifier = Modifier.widthIn(max = 720.dp).focusRequester(first),
            )
        }
        item {
            ListItem(
                selected = orderMode == OrderMode.MOST_USED,
                onClick = { onOrderMode(OrderMode.MOST_USED) },
                headlineContent = { Text("Most used lately") },
                supportingContent = { Text("Launch count, halving in weight every 7 days") },
                modifier = Modifier.widthIn(max = 720.dp),
            )
        }
        item { SectionTitle("Hidden apps") }
        if (hidden.isEmpty()) {
            item { Text("None. Long-press an app on the home screen to hide it.", color = Palette.textDim, modifier = Modifier.padding(8.dp)) }
        } else {
            items(hidden, key = { it.first }) { (pkg, label) ->
                ListItem(
                    selected = false,
                    onClick = { onUnhide(pkg) },
                    headlineContent = { Text(label) },
                    supportingContent = { Text("Select to show it again") },
                    modifier = Modifier.widthIn(max = 720.dp),
                )
            }
        }
        overlaySection(overlay)
        item { SectionTitle("About this TV") }
        item {
            ListItem(
                selected = false,
                onClick = onDiagnostics,
                headlineContent = { Text("Diagnostics") },
                supportingContent = { Text("Permissions, providers and media sessions this TV exposes") },
                modifier = Modifier.widthIn(max = 720.dp),
            )
        }
    }
    LaunchedEffect(Unit) { safely("options focus", Unit) { first.requestFocus() } }
}

/** Options for the screen-time chip drawn over other apps (see overlay/ScreenTimeOverlayService). */
@OptIn(ExperimentalTvMaterial3Api::class)
private fun LazyListScope.overlaySection(o: OverlayPrefs) {
    item { SectionTitle("Screen-time overlay") }
    item {
        val context = LocalContext.current
        val serviceOn = remember { OverlayStatus.serviceEnabled(context) }
        if (!serviceOn) Text(
            "The overlay service is off on this TV. Turn it on with the adb command in the README; these settings apply once it is.",
            color = Palette.textDim, modifier = Modifier.padding(8.dp).widthIn(max = 720.dp),
        )
    }
    item {
        val context = LocalContext.current
        val on = o.enabled && !o.disabledByFailures
        OptionRow(
            "Overlay: ${if (on) "On" else "Off"}",
            when {
                o.disabledByFailures -> "Turned off after repeated errors. Select to turn it back on."
                on -> "Time and screen time in the top-right corner, over other apps"
                else -> "Select to show the time and screen time over other apps"
            },
        ) { OverlaySettings.setEnabled(context, !on) }
    }
    item {
        val context = LocalContext.current
        OptionRow("Size: ${o.size.name}", "Small, medium or large") {
            OverlaySettings.update(context) { it.copy(size = OverlaySize.values()[(it.size.ordinal + 1) % OverlaySize.values().size]) }
        }
    }
    item {
        val context = LocalContext.current
        OptionRow(
            "Mode: ${if (o.mode == OverlayMode.ALWAYS) "Always" else "Smart"}",
            if (o.mode == OverlayMode.ALWAYS) "Visible whenever another app is in front"
            else "Hides during playback, shows for 10 seconds every 15 minutes, stays once a limit is passed",
        ) { OverlaySettings.update(context) { it.copy(mode = if (it.mode == OverlayMode.ALWAYS) OverlayMode.SMART else OverlayMode.ALWAYS) } }
    }
    item {
        val context = LocalContext.current
        OptionRow("Session turns yellow at ${minutes(o.sessionAmberMin)}", "Select to change") {
            OverlaySettings.update(context) { it.copy(sessionAmberMin = OverlaySettings.next(OverlaySettings.SESSION_CHOICES, it.sessionAmberMin)) }
        }
    }
    item {
        val context = LocalContext.current
        OptionRow("Today turns yellow at ${minutes(o.todayAmberMin)}", "Select to change. The day starts at 4 AM") {
            OverlaySettings.update(context) { it.copy(todayAmberMin = OverlaySettings.next(OverlaySettings.TODAY_CHOICES, it.todayAmberMin)) }
        }
    }
    item {
        val context = LocalContext.current
        OptionRow("Reset today's count", "Starts today's total from zero") {
            OverlayBridge.resetToday(context)
            safely("toast", Unit) { android.widget.Toast.makeText(context, "Today's count reset", android.widget.Toast.LENGTH_SHORT).show() }
        }
    }
}

private fun minutes(m: Int): String = OverlayLogic.duration(m * 60_000L)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OptionRow(title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        selected = false,
        onClick = onClick,
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        modifier = Modifier.widthIn(max = 720.dp),
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.accent, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
}
