package com.cleanhome.tv.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.cleanhome.tv.core.safely

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isLeanback: Boolean,
) {
    val component: ComponentName get() = ComponentName(packageName, activityName)
    val key: String get() = "$packageName/$activityName"
}

/** Which launchable apps belong in the Apps row. Pure so it can be unit tested. */
object AppFilter {
    /**
     * - Phone-style (LAUNCHER-only) entries from the TV maker's system image are dropped: on the Haier these are
     *   things like the factory menu, Bluetooth pairing tips and OEM providers. Apps you installed are kept.
     * - Other home-screen apps, the Settings app (the header has a Settings button) and the live TV app
     *   (the Inputs shelf opens it) are dropped.
     */
    fun keep(pkg: String, leanback: Boolean, systemNotUpdated: Boolean, excluded: Set<String>): Boolean =
        pkg !in excluded && (leanback || !systemNotUpdated)
}

object AppRepository {
    /** Packages left out of the Apps row: CleanHome, other launchers, Settings, the live TV app. */
    fun excludedPackages(context: Context): Set<String> {
        val pm = context.packageManager
        val out = mutableSetOf(context.packageName)
        safely("home apps", Unit) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .mapNotNullTo(out) { it.activityInfo?.packageName }
        }
        safely("settings app", Unit) {
            pm.resolveActivity(Intent(android.provider.Settings.ACTION_SETTINGS), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let(out::add)
        }
        safely("live tv app", Unit) {
            val probe = Intent(Intent.ACTION_VIEW, android.media.tv.TvContract.buildChannelUriForPassthroughInput("probe"))
            pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                ?.takeIf { it != "android" }?.let(out::add)
        }
        return out
    }

    /** LEANBACK_LAUNCHER and LAUNCHER activities, deduped by package (leanback wins), filtered by [AppFilter]. */
    fun queryLaunchable(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val excluded = excludedPackages(context)
        val byPackage = LinkedHashMap<String, AppEntry>()
        fun collect(category: String, leanback: Boolean) {
            val infos = safely("query $category", emptyList()) {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
            }
            for (ri in infos) {
                val ai = ri.activityInfo ?: continue
                if (byPackage.containsKey(ai.packageName)) continue
                if (!ai.enabled || ai.applicationInfo?.enabled == false) continue
                val flags = ai.applicationInfo?.flags ?: 0
                val systemNotUpdated = flags and ApplicationInfo.FLAG_SYSTEM != 0 && flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
                if (!AppFilter.keep(ai.packageName, leanback, systemNotUpdated, excluded)) continue
                val label = safely("label ${ai.packageName}", ai.packageName) { ri.loadLabel(pm).toString() }
                byPackage[ai.packageName] = AppEntry(ai.packageName, ai.name, label.ifBlank { ai.packageName }, leanback)
            }
        }
        collect(Intent.CATEGORY_LEANBACK_LAUNCHER, true)
        collect(Intent.CATEGORY_LAUNCHER, false)
        return byPackage.values.toList()
    }

    fun launchIntent(entry: AppEntry): Intent =
        Intent(Intent.ACTION_MAIN)
            .addCategory(if (entry.isLeanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
            .setComponent(entry.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /** Best launch intent for a bare package name (used by Continue watching fallbacks). */
    fun launchIntentForPackage(pm: PackageManager, pkg: String): Intent? = safely("launch intent $pkg", null) {
        (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }
}
