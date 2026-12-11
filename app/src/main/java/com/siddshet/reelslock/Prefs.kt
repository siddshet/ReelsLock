package com.siddshet.reelslock

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.time.LocalDate

/** Small wrapper around SharedPreferences: PIN (stored as a hash), unlock window, daily stats. */
object Prefs {
    private const val FILE = "reels_lock"
    private const val KEY_PIN_HASH = "pin_hash"
    private const val KEY_UNLOCKED_UNTIL = "unlocked_until"
    private const val KEY_BLOCK_DAY = "block_day"
    private const val KEY_BLOCK_COUNT = "block_count"
    private const val SALT = "reels-lock-v1:"

    private fun sp(c: Context): SharedPreferences =
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---- PIN ----
    fun hasPin(c: Context): Boolean = sp(c).contains(KEY_PIN_HASH)

    fun setPin(c: Context, pin: String) {
        sp(c).edit().putString(KEY_PIN_HASH, hash(pin)).apply()
    }

    fun checkPin(c: Context, pin: String): Boolean =
        pin.isNotEmpty() && sp(c).getString(KEY_PIN_HASH, null) == hash(pin)

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((SALT + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    // ---- Lock state ----
    fun unlockFor(c: Context, minutes: Int) {
        sp(c).edit()
            .putLong(KEY_UNLOCKED_UNTIL, System.currentTimeMillis() + minutes * 60_000L)
            .apply()
    }

    fun lockNow(c: Context) {
        sp(c).edit().putLong(KEY_UNLOCKED_UNTIL, 0L).apply()
    }

    fun unlockedUntil(c: Context): Long = sp(c).getLong(KEY_UNLOCKED_UNTIL, 0L)

    fun isLocked(c: Context): Boolean = System.currentTimeMillis() >= unlockedUntil(c)

    // ---- Stats ----
    fun recordBlock(c: Context) {
        val today = LocalDate.now().toString()
        val prefs = sp(c)
        val count = if (prefs.getString(KEY_BLOCK_DAY, null) == today) prefs.getInt(KEY_BLOCK_COUNT, 0) else 0
        prefs.edit().putString(KEY_BLOCK_DAY, today).putInt(KEY_BLOCK_COUNT, count + 1).apply()
    }

    fun blocksToday(c: Context): Int {
        val prefs = sp(c)
        return if (prefs.getString(KEY_BLOCK_DAY, null) == LocalDate.now().toString()) {
            prefs.getInt(KEY_BLOCK_COUNT, 0)
        } else 0
    }
}
