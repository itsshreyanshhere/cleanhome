package com.cleanhome.tv.diag

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.cleanhome.tv.CleanHomeApp
import com.cleanhome.tv.apps.UsageSource
import com.cleanhome.tv.net.NetKind
import com.cleanhome.tv.net.PosterFetcher
import com.cleanhome.tv.overlay.OverlayGuard
import com.cleanhome.tv.overlay.OverlayLogic
import com.cleanhome.tv.overlay.OverlaySettings
import com.cleanhome.tv.overlay.OverlayStatus
import com.cleanhome.tv.system.Inputs
import com.cleanhome.tv.weather.WeatherCodes
import com.cleanhome.tv.weather.WeatherRepository
import com.cleanhome.tv.core.CrashGuard
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.media.MediaHistoryStore
import com.cleanhome.tv.media.MediaListenerService
import com.cleanhome.tv.system.SystemActions
import com.cleanhome.tv.watch.WatchNextRepository

data class DiagLine(val label: String, val value: String, val ok: Boolean? = null)
data class DiagSection(val title: String, val lines: List<DiagLine>)

/** Collects what this TV actually exposes. Runs off the main thread. */
object Diagnostics {
    const val READ_EPG_DATA = "com.android.providers.tv.permission.READ_EPG_DATA"

    fun collect(context: Context): List<DiagSection> {
        val sections = ArrayList<DiagSection>()

        sections += DiagSection("Permissions", buildList {
            add(perm(context, "android.permission.READ_TV_LISTINGS"))
            add(perm(context, READ_EPG_DATA))
            val usage = UsageSource.hasAccess(context)
            add(DiagLine("android.permission.PACKAGE_USAGE_STATS", if (usage) "granted (app op)" else "not granted", usage))
            if (Build.VERSION.SDK_INT >= 30) add(perm(context, "android.permission.QUERY_ALL_PACKAGES"))
            else add(DiagLine("android.permission.QUERY_ALL_PACKAGES", "not needed before Android 11", true))
            val listener = listenerEnabled(context)
            add(DiagLine("Notification listener (media sessions)", if (listener) "enabled" else "not enabled", listener))
            add(perm(context, "android.permission.ACCESS_FINE_LOCATION").let { it.copy(label = it.label + " (Wi-Fi name only)") })
            add(DiagLine("android.permission.INTERNET", "granted at install (weather + posters only)", true))
        })

        val controller = (context.applicationContext as? CleanHomeApp)?.controller
        if (controller != null) {
            val net = controller.network.state.value
            sections += DiagSection("Network", listOf(
                DiagLine("Connection", net.kind.name.lowercase().replaceFirstChar { it.uppercase() }, net.kind != NetKind.OFFLINE),
                DiagLine("Wi-Fi name", net.ssid ?: when {
                    net.kind != NetKind.WIFI -> "n/a"
                    !controller.network.hasLocationPermission() -> "hidden: location permission not granted"
                    !controller.network.locationEnabled() -> "hidden: location is turned off on the TV"
                    else -> "not reported"
                }, net.ssid != null || net.kind != NetKind.WIFI),
                DiagLine("Signal", if (net.kind == NetKind.WIFI) "${net.level}/4" else "n/a"),
            ))

            val w = controller.weather
            val wv = w.weather.value
            sections += DiagSection("Weather (${WeatherRepository.CITY}, api.open-meteo.com)", listOf(
                DiagLine("Forecast", wv?.let { "${it.temp}°, ${WeatherCodes.label(it.code, it.isDay)}, fetched ${ago(it.fetchedAt)}" } ?: "none yet", wv != null),
                DiagLine("Last attempt", if (w.lastAttempt == 0L) "not this session" else ago(w.lastAttempt)),
                DiagLine("Last error", w.lastError ?: "none", w.lastError == null),
            ))

            val b = controller.backdrops
            val files = b.files()
            val current = b.backdrop.value
            val dm = context.resources.displayMetrics
            sections += DiagSection("Backdrops", listOfNotNull(
                DiagLine("Folder", b.folder.absolutePath),
                DiagLine("Photos", files.size.toString(), files.isNotEmpty()),
                DiagLine("Showing", current?.name ?: "none (dark gradient)"),
                current?.let { DiagLine("Decoded at", "${it.image.width}×${it.image.height} (screen ${dm.widthPixels}×${dm.heightPixels})") },
                current?.let { DiagLine("Vignette / glass tint", "clock %.2f, rows %.2f, tint %.2f".format(it.scrimClock, it.scrimRows, it.glassTint)) },
                DiagLine("Next change", java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(b.nextChangeAt()))),
                DiagLine("Refraction edge", if (android.os.Build.VERSION.SDK_INT >= 33) "on (Android 13+)" else "off (needs Android 13)"),
            ))
        }

        val op = OverlaySettings.load(context)
        val svcOn = OverlayStatus.serviceEnabled(context)
        val fmt = { t: Long? -> t?.let { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(it)) } ?: "not yet" }
        sections += DiagSection("Screen-time overlay", listOf(
            DiagLine("Accessibility service", if (svcOn) "enabled" else "not enabled (overlay inactive)", svcOn),
            DiagLine("Service connected", if (OverlayStatus.connected) "yes" else "no", OverlayStatus.connected || !svcOn),
            DiagLine("Chip showing now", if (OverlayStatus.chipVisible) "yes" else "no (hidden over CleanHome)"),
            DiagLine("This session", OverlayLogic.duration(OverlayStatus.sessionMs)),
            DiagLine("Today (since 4 AM)", OverlayLogic.duration(OverlayStatus.todayMs)),
            DiagLine("Last screen off", fmt(OverlayStatus.lastScreenOffAt)),
            DiagLine("Last screen on", fmt(OverlayStatus.lastScreenOnAt)),
            DiagLine("Screensaver active", if (OverlayStatus.dreaming) "yes" else "no"),
            DiagLine("Failures", OverlayGuard.total(context).toString() + if (op.disabledByFailures) " (overlay switched off)" else "", !op.disabledByFailures),
            DiagLine("Settings", "${if (op.enabled) "on" else "off"} · size ${op.size.name} · ${op.mode.name.lowercase()} · yellow at ${OverlayLogic.duration(op.sessionAmberMin * 60_000L)} / ${OverlayLogic.duration(op.todayAmberMin * 60_000L)}"),
        ))

        val (posterCount, posterBytes) = PosterFetcher.cacheStats(context)
        sections += DiagSection("Poster thumbnails", listOf(
            DiagLine("Disk cache", "$posterCount posters, ${posterBytes / 1024} KB"),
            DiagLine("This session", "${PosterFetcher.downloads} downloaded, ${PosterFetcher.failures} failed"),
        ))

        val inputs = Inputs.query(context)
        sections += DiagSection("TV inputs", if (inputs.isEmpty()) listOf(DiagLine("Inputs", "none reported (Inputs shelf hidden)", false))
        else inputs.map { DiagLine(it.label, "${if (it.isTuner) "tuner" else "passthrough"} · ${Inputs.stateLabel(it)} · ${it.id}") })

        val watchNext = WatchNextRepository.queryAll(context)
        sections += DiagSection("watch_next_program", if (watchNext == null) {
            listOf(DiagLine("Query", "failed (no provider or permission denied)", false))
        } else {
            listOf(DiagLine("Total rows visible", watchNext.size.toString(), watchNext.isNotEmpty())) +
                watchNext.groupBy { it.packageName }.toSortedMap().map { (pkg, rows) ->
                    val browsable = rows.count { it.browsable }
                    val schemes = rows.mapNotNull { r -> r.posterUri?.let { Uri.parse(it).scheme } }.distinct()
                    DiagLine(pkg, "${rows.size} rows, $browsable browsable" +
                        if (schemes.isEmpty()) "" else ", art: ${schemes.joinToString("/")}")
                }
        })

        val preview = WatchNextRepository.previewPackages(context)
        sections += DiagSection("preview_program", if (preview == null) {
            listOf(DiagLine("Query", "failed (no provider or permission denied)", false))
        } else {
            listOf(DiagLine("Total rows visible", preview.size.toString(), preview.isNotEmpty())) +
                preview.groupingBy { it }.eachCount().toSortedMap().map { (pkg, n) -> DiagLine(pkg, "$n rows") }
        })

        val media = MediaHistoryStore.load(context)
        sections += DiagSection("Media-session history", listOf(DiagLine("Entries", media.size.toString())) +
            media.take(5).map { DiagLine(it.packageName, it.title.ifBlank { "(no title)" }) })

        sections += DiagSection("Device", buildList {
            add(DiagLine("Resolves as HOME", homeActivity(context)))
            add(DiagLine("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"))
            add(DiagLine("Model", "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})"))
            add(DiagLine("Search intent", SystemActions.searchIntent(context)?.action ?: "none resolves (Search hidden)"))
            add(DiagLine("Safe mode", if (CrashGuard.isSafeMode(context)) "ON" else "off"))
            CrashGuard.lastCrash(context)?.let { add(DiagLine("Last crash", it.lineSequence().take(3).joinToString(" "))) }
        })
        return sections
    }

    private fun ago(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60_000
        return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; m < 48 * 60 -> "${m / 60} h ago"; else -> "${m / 1440} days ago" }
    }

    private fun perm(context: Context, name: String): DiagLine {
        val granted = safely("perm $name", false) { context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED }
        return DiagLine(name, if (granted) "granted" else "not granted", granted)
    }

    fun listenerEnabled(context: Context): Boolean = safely("listener enabled", false) {
        context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(MediaListenerService.component(context))
    }

    fun homeActivity(context: Context): String = safely("resolve home", "unknown") {
        val ri = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
        )
        val ai = ri?.activityInfo ?: return@safely "nothing"
        if (ai.packageName == "android") "none set (system chooser)" else "${ai.packageName}/${ai.name}"
    }
}
