package dev.hossain.weatheralert.ui.addalert

import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Verifies the debounced city suggestion pipeline used by the add-alert screen.
 *
 * The previous implementation launched a new Room flow collector on every keystroke, so results
 * could arrive out of order and collectors accumulated for the lifetime of the presenter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CitySuggestionsTest {
    @Test
    fun `only the latest query is executed after the debounce`() =
        runTest {
            val cityDao = RecordingCityDao()
            val results = mutableListOf<List<City>>()
            // A hot flow, like snapshotFlow in the presenter: it does not complete and flush the
            // pending value early the way flowOf does. A channel buffers values typed before the
            // collector starts.
            val queries = Channel<String>(Channel.UNLIMITED)

            val job =
                launch {
                    queries.receiveAsFlow().toCitySuggestions(cityDao).toList(results)
                }
            queries.trySend("T")
            queries.trySend("To")
            queries.trySend("Tor")

            advanceTimeBy(CITY_SEARCH_DEBOUNCE_MILLIS / 2)
            assertThat(cityDao.queries).isEmpty()

            advanceUntilIdle()

            assertThat(cityDao.queries).containsExactly("Tor")
            assertThat(cityDao.limits).containsExactly(CITY_SEARCH_RESULT_LIMIT)
            assertThat(results.last().single().city).isEqualTo("Tor")
            job.cancel()
        }

    @Test
    fun `blank queries never reach the database`() =
        runTest {
            val cityDao = RecordingCityDao()

            val results = flowOf("", "   ").toCitySuggestions(cityDao).toList()

            assertThat(cityDao.queries).isEmpty()
            assertThat(results).containsExactly(emptyList<List<City>>())
        }

    @Test
    fun `a new query cancels the previous active search`() =
        runTest {
            val cityDao = RecordingCityDao(holdOpen = true)
            val results = mutableListOf<List<City>>()
            val queries = Channel<String>(Channel.UNLIMITED)

            val job =
                launch {
                    queries.receiveAsFlow().toCitySuggestions(cityDao).toList(results)
                }

            queries.trySend("Tor")
            advanceTimeBy(CITY_SEARCH_DEBOUNCE_MILLIS * 2)
            assertThat(cityDao.queries).containsExactly("Tor")
            assertThat(results.last().single().city).isEqualTo("Tor")

            // The first search is still open, like a Room Flow would be. A new query must cancel
            // it instead of leaving it collecting in the background.
            queries.trySend("Van")
            advanceUntilIdle()

            assertThat(cityDao.queries).containsExactly("Tor", "Van").inOrder()
            assertThat(cityDao.cancelledQueries).containsExactly("Tor")
            assertThat(results.last().single().city).isEqualTo("Van")
            job.cancel()
        }

    @Test
    fun `each debounced query produces a new result set`() =
        runTest {
            val cityDao = RecordingCityDao()

            val results = flowOf("Tor", "Van").toCitySuggestions(cityDao).toList()

            assertThat(cityDao.queries).containsExactly("Van").inOrder()
            assertThat(results.last().single().city).isEqualTo("Van")
        }
}

private class RecordingCityDao(
    private val holdOpen: Boolean = false,
) : CityDao {
    val queries = mutableListOf<String>()
    val limits = mutableListOf<Int>()
    val cancelledQueries = mutableListOf<String>()

    override fun searchCitiesByNameStartingWith(
        searchQuery: String,
        limit: Int,
    ): Flow<List<City>> =
        flow {
            queries += searchQuery
            limits += limit
            try {
                emit(listOf(city(searchQuery)))
                if (holdOpen) {
                    // Behaves like a Room Flow: stays subscribed until cancelled.
                    awaitCancellation()
                }
            } catch (error: CancellationException) {
                cancelledQueries += searchQuery
                throw error
            }
        }

    override suspend fun insertCity(city: City) = notUsed()

    override fun insertCitySync(city: City) = notUsed()

    override suspend fun insertCities(cities: List<City>) = notUsed()

    override suspend fun updateCity(city: City) = notUsed()

    override suspend fun deleteCityById(cityId: Long) = notUsed()

    override suspend fun getCityById(cityId: Long): City? = notUsed()

    override fun getAllCities(): Flow<List<City>> = notUsed()

    override fun searchCities(searchQuery: String): Flow<List<City>> = notUsed()

    override fun searchCitiesByName(searchQuery: String): Flow<List<City>> = notUsed()

    override fun searchCitiesByName(
        searchQuery: String,
        limit: Int,
    ): Flow<List<City>> = notUsed()

    override fun getPopularCities(limit: Int): Flow<List<City>> = notUsed()

    override suspend fun getCityCount(): Int = notUsed()

    private fun notUsed(): Nothing = error("Not used by the city suggestion flow")

    private fun city(name: String): City =
        City(
            city = name,
            cityName = name,
            lat = 0.0,
            lng = 0.0,
            country = "Canada",
            iso2 = "CA",
            iso3 = "CAN",
            provStateName = null,
            capital = null,
            population = 1_000,
            id = 1,
        )
}
