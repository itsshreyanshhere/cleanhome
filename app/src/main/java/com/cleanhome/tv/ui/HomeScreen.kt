package com.cleanhome.tv.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.cleanhome.tv.HomeController
import com.cleanhome.tv.HomeState
import com.cleanhome.tv.apps.AppEntry
import com.cleanhome.tv.backdrop.Backdrop
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.net.NetState
import com.cleanhome.tv.system.Inputs
import com.cleanhome.tv.system.SystemActions
import com.cleanhome.tv.weather.Weather
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val H_PAD = 32.dp
private val SHELF_RADIUS = 18.dp
private val ROW_SHAPE = RoundedCornerShape(bottomStart = SHELF_RADIUS, bottomEnd = SHELF_RADIUS)
/** Space between a shelf's edge and its first/last tile; kept while scrolling too. */
private val ROW_INSET = 24.dp

/**
 * Keeps a focused tile inside the row's inset. After scrolling right and coming back, Compose treats the first tile
 * as "already visible" even when it sits flush against the pane edge; this nudges the row back.
 */
suspend fun LazyListState.keepInset(index: Int) {
    delay(16)
    snapshotFlow { isScrollInProgress }.first { !it }
    val info = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val end = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val delta = when {
        info.offset < 0 -> info.offset.toFloat()
        info.offset + info.size > end && info.size <= end -> (info.offset + info.size - end).toFloat()
        else -> 0f
    }
    if (delta != 0f) animateScrollBy(delta)
}

/** Focus modifier for a row item: keep it inside the inset whenever it gains focus. */
@Composable
fun Modifier.insetOnFocus(state: LazyListState, index: Int): Modifier {
    val scope = rememberCoroutineScope()
    return this.onFocusChanged { if (it.isFocused) scope.launch { safely("keep inset", Unit) { state.keepInset(index) } } }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    state: HomeState,
    backdrop: Backdrop?,
    weather: Weather?,
    net: NetState,
    focusResetToken: Int,
    controller: HomeController,
    onOpenOptions: () -> Unit,
) {
    val context = LocalContext.current
    var menuFor by remember { mutableStateOf<AppEntry?>(null) }

    if (state.safeMode) {
        PlainAppsGrid(state.apps, focusResetToken) { controller.launchApp(context, it) }
        return
    }

    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val continueState = rememberLazyListState()
    val appsState = rememberLazyListState()
    val inputsState = rememberLazyListState()
    val firstCard = remember { FocusRequester() }
    val firstApp = remember { FocusRequester() }
    val firstInput = remember { FocusRequester() }
    val hasContinue = state.continueItems.isNotEmpty()
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var hasFocus by remember { mutableStateOf(false) }
    // Whether each row's first tile is focused (the row then slides right to keep the indent).
    var cwFirst by remember { mutableStateOf(false) }
    var appsFirst by remember { mutableStateOf(false) }
    var inputsFirst by remember { mutableStateOf(false) }
    val dialogOpen by rememberUpdatedState(menuFor != null)

    suspend fun focusStart() {
        safely("scroll reset", Unit) {
            scroll.scrollTo(0)
            continueState.scrollToItem(0)
            appsState.scrollToItem(0)
            inputsState.scrollToItem(0)
        }
        awaitFrame()
        val target = if (state.continueItems.isNotEmpty()) firstCard else firstApp
        safely("focus start", Unit) { target.requestFocus() }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { rootSize = it }) {
        BackdropLayer(backdrop)
        ScrimLayer(backdrop?.scrimClock ?: 0.35f, backdrop?.scrimRows ?: 0.30f)

        CompositionLocalProvider(
            LocalBackdrop provides backdrop,
            LocalRootSize provides rootSize,
            LocalTextStyle provides LocalTextStyle.current.copy(letterSpacing = 0.sp),
        ) {
            Column(
                Modifier.fillMaxSize()
                    .onFocusChanged { hasFocus = it.hasFocus }
                    .verticalScroll(scroll)
                    .padding(start = H_PAD, end = H_PAD, top = 24.dp, bottom = 24.dp),
            ) {
                Header(
                    showSearch = state.searchAvailable,
                    net = net,
                    weather = weather,
                    onSearch = { controller.searchIntent()?.let { SystemActions.start(context, it, "Search isn't available") } },
                    onNetwork = { SystemActions.openNetworkSettings(context) },
                    onSettings = { SystemActions.openSettings(context) },
                    onOptions = onOpenOptions,
                    modifier = Modifier.holdHorizontalFocus().onFocusChanged { if (it.hasFocus) scope.launch { scroll.animateScrollTo(0) } },
                )

                if (hasContinue) {
                    Spacer(Modifier.height(11.dp))
                    Shelf("Continue watching") {
                        LazyRow(
                            state = continueState,
                            contentPadding = PaddingValues(start = ROW_INSET, end = ROW_INSET, top = 9.dp, bottom = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth().clip(ROW_SHAPE).keepLeftEdge(cwFirst, CARD_W, 1.08f).holdHorizontalFocus().focusRestorer { firstCard },
                        ) {
                            itemsIndexed(state.continueItems, key = { _, c -> c.key }) { i, item ->
                                ContinueCard(
                                    item = item,
                                    appLabel = state.labels[item.packageName] ?: item.packageName,
                                    onClick = { controller.launchContinue(context, item) },
                                    modifier = (if (i == 0) Modifier.focusRequester(firstCard).onFocusChanged { cwFirst = it.isFocused } else Modifier)
                                        .insetOnFocus(continueState, i),
                                )
                            }
                        }
                    }
                }

                if (state.apps.isNotEmpty()) {
                    Spacer(Modifier.height(11.dp))
                    Shelf("Apps") {
                        LazyRow(
                            state = appsState,
                            contentPadding = PaddingValues(start = ROW_INSET, end = ROW_INSET, top = 9.dp, bottom = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth().clip(ROW_SHAPE).keepLeftEdge(appsFirst, APP_TILE_W, 1.08f).holdHorizontalFocus().focusRestorer { firstApp },
                        ) {
                            itemsIndexed(state.apps, key = { _, a -> a.key }) { i, app ->
                                AppTile(
                                    app = app,
                                    onClick = { controller.launchApp(context, app) },
                                    onLongClick = { menuFor = app },
                                    modifier = (if (i == 0) Modifier.focusRequester(firstApp).onFocusChanged { appsFirst = it.isFocused } else Modifier)
                                        .insetOnFocus(appsState, i),
                                )
                            }
                        }
                    }
                }

                if (state.inputs.isNotEmpty()) {
                    Spacer(Modifier.height(11.dp))
                    Shelf("Inputs") {
                        LazyRow(
                            state = inputsState,
                            contentPadding = PaddingValues(start = ROW_INSET, end = ROW_INSET, top = 9.dp, bottom = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                            modifier = Modifier.fillMaxWidth().clip(ROW_SHAPE).keepLeftEdge(inputsFirst, 131.dp, 1.06f).holdHorizontalFocus().focusRestorer { firstInput },
                        ) {
                            itemsIndexed(state.inputs, key = { _, it -> it.id }) { i, input ->
                                InputChip(
                                    item = input,
                                    onClick = { Inputs.open(context, input) },
                                    modifier = (if (i == 0) Modifier.focusRequester(firstInput).onFocusChanged { inputsFirst = it.isFocused } else Modifier)
                                        .insetOnFocus(inputsState, i),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Initial focus (first Continue watching card, else first app) and again whenever Home is pressed.
    LaunchedEffect(focusResetToken, state.loaded) {
        if (state.loaded) focusStart()
    }
    // If the focused item disappears (hidden, uninstalled, row collapsed), put focus back at the start.
    LaunchedEffect(hasFocus, state.loaded) {
        if (state.loaded && !hasFocus) {
            delay(150)
            if (!hasFocus && !dialogOpen) focusStart()
        }
    }

    menuFor?.let { app ->
        AppMenuDialog(
            label = app.label,
            onAppInfo = { menuFor = null; SystemActions.openAppInfo(context, app.packageName) },
            onHide = { menuFor = null; controller.hide(app.packageName) },
            onDismiss = { menuFor = null },
        )
    }
}

/** Left/Right at either end of a row stays put instead of jumping to another row or the header. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.holdHorizontalFocus(): Modifier = this
    .focusProperties {
        exit = { dir -> if (dir == FocusDirection.Left || dir == FocusDirection.Right) FocusRequester.Cancel else FocusRequester.Default }
    }
    .focusGroup()

/** A glass pane with its title inside, holding one row. Scrolls fully into view when it takes focus. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelf(title: String, content: @Composable () -> Unit) {

    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val margin = with(LocalDensity.current) { 24.dp.toPx() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    GlassPane(
        Modifier.fillMaxWidth()
            .onSizeChanged { size = it }
            .bringIntoViewRequester(requester)
            .onFocusChanged {
                if (it.hasFocus) scope.launch {
                    // Whole shelf plus a margin, so it never sits flush against the screen edge.
                    safely("bring into view", Unit) {
                        requester.bringIntoView(Rect(0f, -margin, size.width.toFloat(), size.height + margin))
                    }
                }
            },
        cornerRadius = SHELF_RADIUS,
    ) {
        Column {
            Text(
                title,
                style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp,
                    shadow = Shadow(Color.Black.copy(alpha = 0.25f), Offset(0f, 1f), 8f)),
                color = Color.White,
                modifier = Modifier.padding(start = ROW_INSET, top = 12.dp),
            )
            content()
        }
    }
}

/** Safe-mode fallback: every app in a plain grid, alphabetical, nothing else. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlainAppsGrid(apps: List<AppEntry>, focusResetToken: Int, onLaunch: (AppEntry) -> Unit) {
    val first = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().background(Palette.background).padding(horizontal = 48.dp, vertical = 27.dp)) {
        Text("Apps", color = Palette.text, modifier = Modifier.padding(bottom = 4.dp))
        Text("Safe mode: CleanHome hit a problem, so only the apps grid is shown.", color = Palette.textDim, modifier = Modifier.padding(bottom = 16.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(APP_TILE_W),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(12.dp),
        ) {
            itemsIndexed(apps, key = { _, a -> a.key }) { i, app ->
                AppTile(app, onClick = { onLaunch(app) }, onLongClick = {}, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier)
            }
        }
    }
    LaunchedEffect(focusResetToken, apps.isNotEmpty()) {
        awaitFrame()
        safely("grid focus", Unit) { first.requestFocus() }
    }
}
