package com.miizix.bullshitblocker.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.miizix.bullshitblocker.core.BlockStats
import com.miizix.bullshitblocker.core.Platform
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(
    name = "blocker",
    // Losing the counters is fine. Crashing, hence no longer blocking, is not.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class BlockerStore(context: Context) {
    private val dataStore = context.applicationContext.dataStore

    val blockedPlatforms: Flow<Set<Platform>> = dataStore.data
        .map { prefs ->
            val allowed = prefs[ALLOWED].orEmpty()
            Platform.entries.filterNot { it.id in allowed }.toSet()
        }
        .distinctUntilChanged()

    val stats: Flow<BlockStats> = dataStore.data.map { it.readStats() }.distinctUntilChanged()

    suspend fun setBlocked(platform: Platform, blocked: Boolean) {
        dataStore.edit { prefs ->
            val allowed = prefs[ALLOWED].orEmpty()
            prefs[ALLOWED] = if (blocked) allowed - platform.id else allowed + platform.id
        }
    }

    suspend fun recordBlock(today: LocalDate): BlockStats =
        dataStore.edit { prefs ->
            val stats = prefs.readStats().plusOneOn(today)
            prefs[TOTAL] = stats.total
            prefs[DAY] = stats.day.toEpochDay()
            prefs[DAY_COUNT] = stats.dayCount
        }.readStats()

    private fun Preferences.readStats() = BlockStats(
        total = this[TOTAL] ?: 0,
        day = LocalDate.ofEpochDay(this[DAY] ?: 0),
        dayCount = this[DAY_COUNT] ?: 0,
    )

    private companion object {
        /** We store what is allowed, not what is blocked, so that new platforms start out blocked. */
        val ALLOWED = stringSetPreferencesKey("allowed_platforms")
        val TOTAL = intPreferencesKey("blocks_total")
        val DAY = longPreferencesKey("blocks_day")
        val DAY_COUNT = intPreferencesKey("blocks_day_count")
    }
}
