package com.cleanhome.tv.system

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.cleanhome.tv.core.safely

/** Intents for the top bar and long-press menu. Every launch is wrapped; failures show a short toast. */
object SystemActions {
    const val ACTION_GLOBAL_SEARCH = "android.search.action.GLOBAL_SEARCH"

    /** ACTION_ASSIST first, then GLOBAL_SEARCH; null when neither resolves (Search is then hidden). */
    fun searchIntent(context: Context): Intent? = safely("resolve search", null) {
        val pm = context.packageManager
        listOf(Intent(Intent.ACTION_ASSIST), Intent(ACTION_GLOBAL_SEARCH))
            .map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .firstOrNull { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY) != null }
    }

    /** Network settings (Wi-Fi/Ethernet page on TV), falling back to general settings. */
    fun openNetworkSettings(context: Context) {
        for (action in listOf(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)) {
            if (start(context, Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) return
        }
        openSettings(context)
    }

    fun openSettings(context: Context) =
        start(context, Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Couldn't open Settings")

    fun openAppInfo(context: Context, pkg: String) = start(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        "Couldn't open app info",
    )

    /** Starts [intent]; returns false (after an optional toast) instead of throwing. */
    fun start(context: Context, intent: Intent, failureMessage: String? = null): Boolean {
        val ok = try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        } catch (t: Throwable) {
            false
        }
        if (!ok && failureMessage != null) {
            safely("toast", Unit) { Toast.makeText(context, failureMessage, Toast.LENGTH_SHORT).show() }
        }
        return ok
    }

    /** Parses a Watch Next intent URI, stripping URI-grant flags and selectors before it is started. */
    fun parseProgramIntent(uri: String): Intent? = safely("parse intent uri", null) {
        Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).apply {
            selector = null
            removeFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
