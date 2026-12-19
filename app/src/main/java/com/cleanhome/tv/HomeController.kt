package com.cleanhome.tv

import android.content.Context
import android.content.Intent
import android.util.Log
import com.cleanhome.tv.apps.AppEntry
import com.cleanhome.tv.apps.AppOrdering
import com.cleanhome.tv.apps.AppRepository
import com.cleanhome.tv.apps.LocalStore
import com.cleanhome.tv.apps.OrderMode
import com.cleanhome.tv.apps.UsageSignals
import com.cleanhome.tv.apps.UsageSource
import com.cleanhome.tv.core.CrashGuard
import com.cleanhome.tv.core.TAG
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.media.MediaHistoryStore
import com.cleanhome.tv.backdrop.BackdropRepository
import com.cleanhome.tv.backdrop.BackdropSchedule
import com.cleanhome.tv.net.NetworkMonitor
import com.cleanhome.tv.system.Inputs
import com.cleanhome.tv.system.SystemActions
import com.cleanhome.tv.system.TvInputItem
import com.cleanhome.tv.weather.WeatherRepository
import com.cleanhome.tv.watch.ContinueItem
import com.cleanhome.tv.watch.ContinueMerge
import com.cleanhome.tv.watch.WatchNextLogic
import com.cleanhome.tv.watch.WatchNextRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeState(
    val loaded: Boolean = false,
    val apps: List<AppEntry> = emptyList(),
    val continueItems: List<ContinueItem> = emptyList(),
    /** App label per package shown in Continue watching (badge description, fallback title). */
    val labels: Map<String, String> = emptyMap(),
    val searchAvailable: Boolean = false,
    val inputs: List<TvInputItem> = emptyList(),
    /** True after a crash loop or an unexpected failure: show only a plain apps grid. */
    val safeMode: Boolean = false,
)

/** Owns all home-screen data. Lives in the Application so it survives activity recreation. */
class HomeController(private val app: Context) {
    val store = LocalStore(app)
    val backdrops = BackdropRepository(app)
    val weather = WeatherRepository(app)
    val network = NetworkMonitor(app)
    @Volatile private var screenW = 1920
    @Volatile private var screenH = 1080
    private var tickerJob: Job? = null
    private val _state = MutableStateFlow(HomeState(safeMode = CrashGuard.isSafeMode(app)))
    val state: StateFlow<HomeState> = _state

    /** Set when a refresh throws unexpectedly; holds for the life of the process. */
    @Volatile private var runtimeFailure = false

    private val errors = CoroutineExceptionHandler { _, t ->
        Log.e(TAG, "home refresh failed, degrading to plain grid", t)
        runtimeFailure = true
        _state.value = _state.value.copy(safeMode = true, loaded = true)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errors)
    private var continueJob: Job? = null
    private var appsJob: Job? = null

    init {
        network.start()
        scope.launch { store.orderMode.drop(1).collect { refreshApps() } }
        scope.launch { store.hidden.drop(1).collect { refreshApps() } }
        scope.launch { MediaHistoryStore.entries.drop(1).collect { refreshContinue(debounceMs = 300) } }
    }

    /** Called from onResume: everything is recomputed (order, rows, top bar availability). */
    fun refreshAll() {
        // Crash-loop safe mode expires on its own (CrashGuard.WINDOW_MS after the last crash).
        val safe = runtimeFailure || CrashGuard.isSafeMode(app)
        // Entering safe mode applies at once; leaving it waits for fresh data so initial focus lands correctly.
        if (safe && !_state.value.safeMode) _state.value = _state.value.copy(safeMode = true)
        scope.launch {
            val apps = async(Dispatchers.IO) { computeApps(safe) }
            val cont = async(Dispatchers.IO) { computeContinue(safe) }
            val search = async(Dispatchers.IO) { SystemActions.searchIntent(app) != null }
            val inputs = async(Dispatchers.IO) { if (safe) emptyList() else Inputs.query(app) }
            if (!safe) launch(Dispatchers.IO) { backdrops.refresh(screenW, screenH) }
            if (!safe) launch(Dispatchers.IO) { weather.refreshIfStale() }
            val (items, labels) = cont.await()
            _state.value = _state.value.copy(
                loaded = true,
                safeMode = safe,
                apps = apps.await(),
                continueItems = items,
                labels = labels,
                searchAvailable = search.await(),
                inputs = inputs.await(),
            )
        }
    }

    /** Pixel size of the screen: backdrops are decoded at this size rather than their full 4K. */
    fun setScreenSize(w: Int, h: Int) {
        if (w > 0 && h > 0) { screenW = w; screenH = h }
    }

    fun rescanBackdrops(forceNext: Boolean) {
        scope.launch(Dispatchers.IO) { backdrops.refresh(screenW, screenH, forceNext) }
    }

    fun refreshInputs() {
        scope.launch {
            val inputs = withContext(Dispatchers.IO) { Inputs.query(app) }
            _state.value = _state.value.copy(inputs = inputs)
        }
    }

    /** While the home screen is in front: new photo on the hour, weather at most hourly. */
    fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                delay(BackdropSchedule.msUntilNextHour(System.currentTimeMillis()) + 1_000)
                if (_state.value.safeMode) continue
                withContext(Dispatchers.IO) {
                    backdrops.refresh(screenW, screenH)
                    weather.refreshIfStale()
                }
            }
        }
    }

    fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun refreshApps() {
        appsJob?.cancel()
        appsJob = scope.launch {
            val apps = withContext(Dispatchers.IO) { computeApps() }
            _state.value = _state.value.copy(apps = apps, loaded = true)
        }
    }

    fun refreshContinue(debounceMs: Long = 0) {
        continueJob?.cancel()
        continueJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            val (items, labels) = withContext(Dispatchers.IO) { computeContinue() }
            _state.value = _state.value.copy(continueItems = items, labels = labels)
        }
    }

    private fun computeApps(safe: Boolean = _state.value.safeMode): List<AppEntry> {
        val all = AppRepository.queryLaunchable(app)
        val hidden = store.hidden.value
        val visible = all.filter { it.packageName !in hidden }
        if (safe) return visible.sortedBy { it.label.lowercase() }
        val (sysLast, sysLaunches) = UsageSource.read(app)
        val signals = UsageSignals(store.allLaunches(), sysLast, sysLaunches)
        return AppOrdering.order(visible, { it.packageName }, { it.label }, store.orderMode.value, signals, System.currentTimeMillis())
    }

    private fun computeContinue(safe: Boolean = _state.value.safeMode): Pair<List<ContinueItem>, Map<String, String>> {
        if (safe) return emptyList<ContinueItem>() to emptyMap()
        val tier1 = WatchNextLogic.filterAndSort(WatchNextRepository.queryAll(app).orEmpty())
        val tier2 = MediaHistoryStore.load(app)
        val pm = app.packageManager
        val labels = HashMap<String, String>()
        val items = ContinueMerge.merge(tier1, tier2).filter { item ->
            val label = labels[item.packageName] ?: safely("installed ${item.packageName}", null) {
                pm.getApplicationLabel(pm.getApplicationInfo(item.packageName, 0)).toString()
            }?.also { labels[item.packageName] = it }
            label != null // drop rows whose app is gone
        }
        return items to labels
    }

    // ---- actions ----

    fun launchApp(context: Context, entry: AppEntry) {
        val ok = SystemActions.start(context, AppRepository.launchIntent(entry)) ||
            AppRepository.launchIntentForPackage(context.packageManager, entry.packageName)
                ?.let { SystemActions.start(context, it, "Couldn't open ${entry.label}") } == true
        if (ok) store.recordLaunch(entry.packageName)
    }

    fun launchContinue(context: Context, item: ContinueItem) {
        val viaIntent = item.intentUri?.let { SystemActions.parseProgramIntent(it) }
            ?.let { SystemActions.start(context, it) } == true
        val ok = viaIntent || AppRepository.launchIntentForPackage(context.packageManager, item.packageName)
            ?.let { SystemActions.start(context, it, "Couldn't open the app") } == true
        if (ok) store.recordLaunch(item.packageName)
    }

    fun hide(pkg: String) {
        // Drop it from the row immediately so focus can move before the full refresh lands.
        _state.value = _state.value.copy(apps = _state.value.apps.filter { it.packageName != pkg })
        store.setHidden(pkg, true)
    }
    fun unhide(pkg: String) = store.setHidden(pkg, false)
    fun setOrderMode(mode: OrderMode) = store.setOrderMode(mode)

    fun labelFor(pkg: String): String = safely("label", pkg) {
        val pm = app.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }

    fun searchIntent(): Intent? = SystemActions.searchIntent(app)
}
