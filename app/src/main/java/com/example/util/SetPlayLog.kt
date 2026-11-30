package com.example.util

import android.util.Log

/**
 * Lightweight logging facade that always redacts sensitive credentials (Xtream URL path tokens,
 * query credentials, and explicit secrets) via [SecurityManager.redactSensitiveText] before
 * forwarding to [android.util.Log].
 */
object SetPlayLog {

    fun d(tag: String, msg: String, vararg secrets: String) {
        val safeMsg = SecurityManager.redactSensitiveText(msg, *secrets)
        runCatching { Log.d(tag, safeMsg) }
    }

    fun w(tag: String, msg: String, throwable: Throwable? = null, vararg secrets: String) {
        val safeMsg = SecurityManager.redactSensitiveText(msg, *secrets)
        runCatching {
            if (throwable != null) {
                val safeReason = SecurityManager.redactSensitiveText(throwable.message, *secrets)
                Log.w(tag, "$safeMsg (${throwable.javaClass.simpleName}: $safeReason)")
            } else {
                Log.w(tag, safeMsg)
            }
        }
    }

    fun e(tag: String, msg: String, throwable: Throwable? = null, vararg secrets: String) {
        val safeMsg = SecurityManager.redactSensitiveText(msg, *secrets)
        runCatching {
            if (throwable != null) {
                val safeReason = SecurityManager.redactSensitiveText(throwable.message, *secrets)
                Log.e(tag, "$safeMsg (${throwable.javaClass.simpleName}: $safeReason)")
            } else {
                Log.e(tag, safeMsg)
            }
        }
    }
}
