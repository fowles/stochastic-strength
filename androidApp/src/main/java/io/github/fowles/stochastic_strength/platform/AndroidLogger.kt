package io.github.fowles.stochastic_strength.platform

import android.util.Log

object AndroidLogger : Logger {
    override fun info(tag: String, message: String) {
        Log.i(tag, message)
    }

    override fun warn(tag: String, message: String, throwable: Throwable?) {
        Log.w(tag, message, throwable)
    }
}
