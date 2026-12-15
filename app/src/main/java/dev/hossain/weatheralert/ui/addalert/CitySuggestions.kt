package dev.hossain.weatheralert.ui.addalert

import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/** Wait time before a typed query is executed, so typing does not hit the database per character. */
internal const val CITY_SEARCH_DEBOUNCE_MILLIS = 250L

/** Maximum number of city suggestions shown for a query. */
internal const val CITY_SEARCH_RESULT_LIMIT = 20

/**
 * Turns a stream of typed queries into city suggestions.
 *
 * Only the latest query is executed: previous database flows are cancelled by [flatMapLatest], and
 * blank input never reaches the database. This replaces the per-keystroke `collect` that used to
 * leak a Room flow collector on every character and race results into shared state.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
internal fun Flow<String>.toCitySuggestions(cityDao: CityDao): Flow<List<City>> =
    debounce(CITY_SEARCH_DEBOUNCE_MILLIS)
        .distinctUntilChanged()
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                cityDao.searchCitiesByNameStartingWith(
                    searchQuery = query,
                    limit = CITY_SEARCH_RESULT_LIMIT,
                )
            }
        }
