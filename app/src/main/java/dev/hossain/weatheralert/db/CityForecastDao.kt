package dev.hossain.weatheralert.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CityForecastDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCityForecast(cityForecast: CityForecast): Long

    @Update
    suspend fun updateCityForecast(cityForecast: CityForecast)

    @Delete
    suspend fun deleteCityForecast(cityForecast: CityForecast)

    @Query("DELETE FROM city_forecasts WHERE forecast_id = :forecastId")
    suspend fun deleteCityForecastById(forecastId: Long)

    @Query("SELECT * FROM city_forecasts WHERE forecast_id = :forecastId")
    suspend fun getCityForecastById(forecastId: Long): CityForecast?

    /**
     * Get latest forecast for a city.
     *
     * In future, we may have to cleanup the table to keep only latest forecast for each city.
     * However, this is not required for now.
     */
    @Query("SELECT * FROM city_forecasts WHERE city_id = :cityId ORDER BY created_at DESC")
    suspend fun getCityForecastsByCityId(cityId: Long): List<CityForecast>

    @Query("SELECT * FROM city_forecasts WHERE city_id = :cityId ORDER BY created_at DESC")
    fun getCityForecastsByCityIdFlow(cityId: Long): Flow<List<CityForecast>>

    /**
     * Get forecast by alert id and city id.
     */
    @Query("SELECT * FROM city_forecasts WHERE alert_id = :alertId AND city_id = :cityId ORDER BY created_at DESC")
    suspend fun getCityForecastByAlertIdAndCityId(
        alertId: Long,
        cityId: Long,
    ): CityForecast?

    /**
     * Get forecast by alert id and city id as a Flow for reactive updates.
     */
    @Query("SELECT * FROM city_forecasts WHERE alert_id = :alertId AND city_id = :cityId ORDER BY created_at DESC")
    fun getCityForecastByAlertIdAndCityIdFlow(
        alertId: Long,
        cityId: Long,
    ): Flow<CityForecast?>

    /**
     * Counts all cached forecasts across all cities.
     */
    @Query("SELECT COUNT(*) FROM city_forecasts")
    suspend fun getForecastCount(): Int

    /**
     * Deletes all cached forecasts.
     *
     * @return Number of forecast rows deleted
     */
    @Query("DELETE FROM city_forecasts")
    suspend fun deleteAllForecasts(): Int
}
