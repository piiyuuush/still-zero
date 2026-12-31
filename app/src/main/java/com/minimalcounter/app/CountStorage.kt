package com.minimalcounter.app

import android.content.Context

class CountStorage(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCount(): Int = prefs.getInt(KEY_COUNT, 0).coerceAtLeast(0)

    fun saveCount(value: Int) {
        prefs.edit().putInt(KEY_COUNT, value.coerceAtLeast(0)).apply()
    }

    companion object {
        private const val PREFS_NAME = "minimal_counter_prefs"
        const val KEY_COUNT = "minimal_bw_counter_value_v1"
    }
}
