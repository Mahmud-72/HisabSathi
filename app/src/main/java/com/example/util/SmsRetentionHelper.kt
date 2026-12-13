package com.example.util

import java.util.Calendar
import kotlin.math.max

/**
 * Per-record 3-month retention helper for sent SMS history.
 * Uses java.util.Calendar instead of java.time to guarantee minSdk 24 compatibility
 * without core library desugaring.
 */
object SmsRetentionHelper {

    const val RETENTION_MONTHS = 3
    const val MILLIS_PER_DAY = 86_400_000L
    const val MAX_OFFLINE_FORWARD_JUMP_MS = 7L * MILLIS_PER_DAY
    const val WARNING_DAYS_THRESHOLD = 7

    fun computeExpiryEpochMs(sentAtEpochMs: Long): Long {
        val base = max(0L, sentAtEpochMs)
        val cal = Calendar.getInstance()
        cal.timeInMillis = base
        cal.add(Calendar.MONTH, RETENTION_MONTHS)
        return cal.timeInMillis
    }

    fun resolveExpiryEpochMs(sentAtEpochMs: Long, storedExpiresAtEpochMs: Long): Long {
        return if (storedExpiresAtEpochMs > sentAtEpochMs) {
            storedExpiresAtEpochMs
        } else {
            computeExpiryEpochMs(sentAtEpochMs)
        }
    }

    fun isExpired(sentAtEpochMs: Long, storedExpiresAtEpochMs: Long, nowMs: Long): Boolean {
        return nowMs >= resolveExpiryEpochMs(sentAtEpochMs, storedExpiresAtEpochMs)
    }

    fun daysRemaining(sentAtEpochMs: Long, storedExpiresAtEpochMs: Long, nowMs: Long): Int {
        val expiry = resolveExpiryEpochMs(sentAtEpochMs, storedExpiresAtEpochMs)
        val diff = expiry - nowMs
        if (diff <= 0L) return 0
        return ((diff + MILLIS_PER_DAY - 1L) / MILLIS_PER_DAY).toInt()
    }

    /**
     * Guards against accidental/manual huge forward clock jumps on the device.
     * If the local clock jumped more than 7 days past the last trusted timestamp,
     * callers must verify with Firestore server time before performing irreversible deletes.
     */
    fun isClockForwardJumpSuspicious(wallNowMs: Long, lastTrustedEpochMs: Long): Boolean {
        if (lastTrustedEpochMs <= 0L) return false
        return (wallNowMs - lastTrustedEpochMs) > MAX_OFFLINE_FORWARD_JUMP_MS
    }
}
