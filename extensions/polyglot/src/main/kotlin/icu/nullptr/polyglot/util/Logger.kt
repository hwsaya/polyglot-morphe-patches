package icu.nullptr.polyglot.util

import android.util.Log
import icu.nullptr.polyglot.core.PolyglotCore

fun logV(tag: String, message: String, tr: Throwable? = null) {
    PolyglotCore.log(Log.VERBOSE, tag, message, tr)
    FileLogger.append(Log.VERBOSE, tag, message, tr)
}

fun logD(tag: String, message: String, tr: Throwable? = null) {
    PolyglotCore.log(Log.DEBUG, tag, message, tr)
    FileLogger.append(Log.DEBUG, tag, message, tr)
}

fun logI(tag: String, message: String, tr: Throwable? = null) {
    PolyglotCore.log(Log.INFO, tag, message, tr)
    FileLogger.append(Log.INFO, tag, message, tr)
}

fun logW(tag: String, message: String, tr: Throwable? = null) {
    PolyglotCore.log(Log.WARN, tag, message, tr)
    FileLogger.append(Log.WARN, tag, message, tr)
}

fun logE(tag: String, message: String, tr: Throwable? = null) {
    PolyglotCore.log(Log.ERROR, tag, message, tr)
    FileLogger.append(Log.ERROR, tag, message, tr)
}
