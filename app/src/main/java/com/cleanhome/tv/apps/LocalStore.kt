package com.cleanhome.tv.apps

import android.content.Context
import com.cleanhome.tv.core.safely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** CleanHome's own records: launch timestamps, hidden apps and the ordering setting. */
class LocalStore(context: Context) {
    private val launches = context.getSharedPreferences("launches", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _orderMode = MutableStateFlow(readOrderMode())
    val orderMode: StateFlow<OrderMode> = _orderMode
    private val _hidden = MutableStateFlow(readHidden())
    val hidden: StateFlow<Set<String>> = _hidden

    fun recordLaunch(pkg: String, now: Long = System.currentTimeMillis()) = safely("record launch", Unit) {
        val times = (readLaunches(pkg) + now).filter { now - it <= KEEP_MS }.takeLast(MAX_PER_APP)
        launches.edit().putString(pkg, times.joinToString(",")).apply()
    }

    fun allLaunches(): Map<String, List<Long>> = safely("read launches", emptyMap()) {
        launches.all.mapNotNull { (k, v) -> (v as? String)?.let { k to parse(it) } }.toMap()
    }

    private fun readLaunches(pkg: String) = parse(launches.getString(pkg, "") ?: "")
    private fun parse(s: String) = s.split(',').mapNotNull { it.trim().toLongOrNull() }

    fun setOrderMode(mode: OrderMode) {
        settings.edit().putString(KEY_ORDER, mode.name).apply()
        _orderMode.value = mode
    }

    private fun readOrderMode(): OrderMode = safely("read order", OrderMode.LAST_OPENED) {
        OrderMode.valueOf(settings.getString(KEY_ORDER, OrderMode.LAST_OPENED.name)!!)
    }

    fun setHidden(pkg: String, hidden: Boolean) {
        val next = if (hidden) _hidden.value + pkg else _hidden.value - pkg
        settings.edit().putStringSet(KEY_HIDDEN, next).apply()
        _hidden.value = next
    }

    private fun readHidden(): Set<String> = safely("read hidden", emptySet()) {
        settings.getStringSet(KEY_HIDDEN, emptySet())!!.toSet()
    }

    companion object {
        private const val KEY_ORDER = "order_mode"
        private const val KEY_HIDDEN = "hidden"
        private const val MAX_PER_APP = 200
        private const val KEEP_MS = 90L * 24 * 60 * 60 * 1000
    }
}
