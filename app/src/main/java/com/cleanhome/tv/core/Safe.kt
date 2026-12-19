package com.cleanhome.tv.core

import android.util.Log

const val TAG = "CleanHome"

/** Runs [block]; on any failure logs it and returns [fallback]. Every provider query, intent launch and
 *  permission-gated call goes through this so the home screen never dies on a misbehaving device. */
inline fun <T> safely(what: String, fallback: T, block: () -> T): T =
    try {
        block()
    } catch (t: Throwable) {
        Log.w(TAG, "$what failed: ${t.javaClass.simpleName}: ${t.message}")
        fallback
    }
