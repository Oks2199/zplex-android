package zechs.zplex.ui.home

import android.content.Context
import zechs.zplex.data.model.tmdb.availability.WatchProvider

internal class DiscoveryPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("home_discovery", Context.MODE_PRIVATE)

    fun getPlatforms(): List<WatchProvider> =
        preferences.getStringSet("platforms", emptySet()).orEmpty().mapNotNull { value ->
            val id = value.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
            WatchProvider(id, value.substringAfter(':'))
        }.sortedBy { it.providerName }

    fun savePlatforms(platforms: List<WatchProvider>) {
        preferences.edit().putStringSet("platforms", platforms.mapTo(mutableSetOf()) {
            "${it.providerId}:${it.providerName}"
        }).apply()
    }
}
