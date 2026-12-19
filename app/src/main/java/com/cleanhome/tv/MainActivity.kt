package com.cleanhome.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.tv.TvInputManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.overlay.OverlayBridge
import com.cleanhome.tv.overlay.OverlaySettings
import com.cleanhome.tv.ui.CleanHomeTheme
import com.cleanhome.tv.ui.DiagnosticsScreen
import com.cleanhome.tv.ui.HomeScreen
import com.cleanhome.tv.ui.ImageCache
import com.cleanhome.tv.ui.OptionsScreen
import com.cleanhome.tv.watch.WatchNextRepository

enum class Screen { Home, Options, Diagnostics }

class MainActivity : ComponentActivity() {
    private val controller by lazy { (application as CleanHomeApp).controller }
    private var screen by mutableStateOf(Screen.Home)
    /** Bumped when the Home key is pressed: the home screen moves focus back to its first item. */
    private var focusResetToken by mutableIntStateOf(0)

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            intent.data?.schemeSpecificPart?.let { ImageCache.invalidatePackage(it) }
            controller.refreshApps()
            controller.refreshContinue()
        }
    }

    private val watchNextObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = controller.refreshContinue(debounceMs = 500)
    }

    /** HDMI plugged/unplugged, inputs added or renamed: refresh the Inputs shelf live. */
    private val inputCallback = object : TvInputManager.TvInputCallback() {
        override fun onInputStateChanged(inputId: String, state: Int) = controller.refreshInputs()
        override fun onInputAdded(inputId: String) = controller.refreshInputs()
        override fun onInputRemoved(inputId: String) = controller.refreshInputs()
        override fun onInputUpdated(inputId: String) = controller.refreshInputs()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OverlaySettings.load(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (screen) {
                    Screen.Home -> Unit // Back on the home screen does nothing.
                    Screen.Options -> screen = Screen.Home
                    Screen.Diagnostics -> screen = Screen.Options
                }
            }
        })

        setContent {
            CleanHomeTheme {
                val state by controller.state.collectAsState()
                val backdrop by controller.backdrops.backdrop.collectAsState()
                val weather by controller.weather.weather.collectAsState()
                val net by controller.network.state.collectAsState()
                val overlayPrefs by OverlaySettings.prefs.collectAsState()
                val orderMode by controller.store.orderMode.collectAsState()
                val hidden by controller.store.hidden.collectAsState()
                when (screen) {
                    Screen.Home -> HomeScreen(
                        state = state,
                        backdrop = backdrop,
                        weather = weather,
                        net = net,
                        focusResetToken = focusResetToken,
                        controller = controller,
                        onOpenOptions = { screen = Screen.Options },
                    )
                    Screen.Options -> OptionsScreen(
                        overlay = overlayPrefs,
                        orderMode = orderMode,
                        hidden = hidden.map { it to controller.labelFor(it) }.sortedBy { it.second.lowercase() },
                        onOrderMode = controller::setOrderMode,
                        onUnhide = controller::unhide,
                        onDiagnostics = { screen = Screen.Diagnostics },
                    )
                    Screen.Diagnostics -> DiagnosticsScreen()
                }
            }
        }

        safely("register package receiver", Unit) {
            registerReceiver(packageReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            })
        }
        safely("register watch next observer", Unit) {
            contentResolver.registerContentObserver(WatchNextRepository.uri, true, watchNextObserver)
        }
        safely("register input callback", Unit) {
            getSystemService(TvInputManager::class.java)?.registerCallback(inputCallback, Handler(Looper.getMainLooper()))
        }
        resources.displayMetrics.let { controller.setScreenSize(it.widthPixels, it.heightPixels) }
    }

    override fun onResume() {
        super.onResume()
        controller.refreshAll()
        controller.startTicker()
        OverlayBridge.setLauncherResumed(true) // screen-time chip hides over CleanHome itself
    }

    override fun onPause() {
        OverlayBridge.setLauncherResumed(false)
        controller.stopTicker()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // HOME pressed (whether we were in front or another app was): back to the start of the home screen.
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) {
            screen = Screen.Home
            focusResetToken++
        }
    }

    override fun onDestroy() {
        safely("unregister receiver", Unit) { unregisterReceiver(packageReceiver) }
        safely("unregister observer", Unit) { contentResolver.unregisterContentObserver(watchNextObserver) }
        safely("unregister input callback", Unit) { getSystemService(TvInputManager::class.java)?.unregisterCallback(inputCallback) }
        super.onDestroy()
    }
}
