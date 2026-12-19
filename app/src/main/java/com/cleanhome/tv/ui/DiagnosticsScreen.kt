package com.cleanhome.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.diag.DiagSection
import com.cleanhome.tv.diag.Diagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DiagnosticsScreen() {
    val context = LocalContext.current
    var sections by remember { mutableStateOf<List<DiagSection>?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    LaunchedEffect(generation) {
        sections = withContext(Dispatchers.IO) {
            safely("diagnostics", listOf(DiagSection("Error", emptyList()))) { Diagnostics.collect(context) }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Palette.background).padding(horizontal = 96.dp),
        contentPadding = PaddingValues(vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item { Text("Diagnostics", style = MaterialTheme.typography.headlineMedium, color = Palette.text) }
        item {
            ListItem(
                selected = false,
                onClick = { sections = null; generation++ },
                headlineContent = { Text(if (sections == null) "Collecting…" else "Refresh") },
                modifier = Modifier.padding(top = 12.dp).focusRequester(first),
            )
        }
        sections?.forEach { section ->
            item(key = "h:" + section.title) { SectionTitle(section.title) }
            items(section.lines, key = { "l:" + section.title + ":" + it.label }) { line ->
                var focused by remember { mutableStateOf(false) }
                ListItem(
                    selected = false,
                    onClick = {},
                    headlineContent = { Text(line.label, style = MaterialTheme.typography.bodyMedium) },
                    trailingContent = {
                        Text(
                            line.value,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (focused) Palette.onPillFocused else when (line.ok) {
                                true -> Palette.good; false -> Palette.bad; null -> Palette.text
                            },
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Palette.surface.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                )
            }
        }
    }
    LaunchedEffect(Unit) { safely("diag focus", Unit) { first.requestFocus() } }
}
