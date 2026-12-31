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
            val optedIn = prefs[OPTED_IN].orEmpty()
            Platform.entries.filter { if (it.blockedByDefault) it.id !in allowed else it.id in optedIn }.toSet()
        }
        .distinctUntilChanged()

    val stats: Flow<BlockStats> = dataStore.data.map { it.readStats() }.distinctUntilChanged()

    suspend fun setBlocked(platform: Platform, blocked: Boolean) {
        dataStore.edit { prefs ->
            // Only what differs from the default is stored.
            val key = if (platform.blockedByDefault) ALLOWED else OPTED_IN
            val current = prefs[key].orEmpty()
            prefs[key] = if (blocked == platform.blockedByDefault) current - platform.id else current + platform.id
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
        /** We store what is allowed, not what is blocked, so that new platforms blocked by default start out blocked. */
        val ALLOWED = stringSetPreferencesKey("allowed_platforms")

        /** The opposite, for those that are not. */
        val OPTED_IN = stringSetPreferencesKey("opted_in_platforms")
        val TOTAL = intPreferencesKey("blocks_total")
        val DAY = longPreferencesKey("blocks_day")
        val DAY_COUNT = intPreferencesKey("blocks_day_count")
    }
}
