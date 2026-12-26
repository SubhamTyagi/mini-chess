package io.github.subhamtyagi.mini.chess.positionocr

import android.util.Log

/**
 * Lightweight logger for the `:positionOCR` module.
 */
object OcrLogger {
    private const val TAG = "PositionOCR"

    fun d(message: String) {
        try {
            Log.d(TAG, message)
        } catch (_: RuntimeException) {
            // Safe fallback when invoked from pure JVM unit tests.
        }
    }

    fun e(message: String, throwable: Throwable? = null) {
        try {
            if (throwable != null) {
                Log.e(TAG, message, throwable)
            } else {
                Log.e(TAG, message)
            }
        } catch (_: RuntimeException) {
            // Safe fallback when invoked from pure JVM unit tests.
        }
    }
}
