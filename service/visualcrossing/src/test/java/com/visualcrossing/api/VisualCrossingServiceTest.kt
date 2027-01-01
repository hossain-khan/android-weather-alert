package com.visualcrossing.api

import com.google.common.truth.Truth.assertThat
import com.slack.eithernet.ApiResult
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests [VisualCrossingService] using [MockWebServer].
 */
@RunWith(RobolectricTestRunner::class)
class VisualCrossingServiceTest {
    private lateinit var mockWebServer: MockWebServer
    private lateinit var visualCrossingService: VisualCrossingService

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        visualCrossingService =
            VisualCrossingServiceBuilder.provideVisualCrossingService(
                baseUrl = mockWebServer.url("/"),
            )
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun `given timeline forecast response - parses data`() =
        runTest {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "latitude": 42.8864,
                          "longitude": -78.8786,
                          "resolvedAddress": "Buffalo, NY, United States",
                          "address": "42.8864,-78.8786",
                          "timezone": "America/New_York",
                          "tzoffset": -5.0,
                          "days": [
                            {
                              "datetime": "2025-02-05",
                              "datetimeEpoch": 1738731600,
                              "precip": 5.2,
                              "snow": 3.5,
                              "preciptype": ["snow"],
                              "hours": [
                                {
                                  "datetime": "12:00:00",
                                  "datetimeEpoch": 1738774800,
                                  "precip": 1.5,
                                  "snow": 2.0,
                                  "preciptype": ["snow"]
                                }
                              ]
                            }
                          ]
                        }
                        """.trimIndent(),
                    ),
            )

            val result =
                visualCrossingService.getForecastWeather(
                    location = "42.8864,-78.8786",
                    apiKey = "TESTKEY123456789012345678",
                )

            assertThat(result).isInstanceOf(ApiResult.Success::class.java)
            val response = (result as ApiResult.Success).value
            assertThat(response.latitude).isEqualTo(42.8864)
            assertThat(response.longitude).isEqualTo(-78.8786)
            assertThat(response.days).hasSize(1)
            assertThat(response.days.first().hours).hasSize(1)
            assertThat(
                response.days
                    .first()
                    .hours
                    .first()
                    .snow,
            ).isEqualTo(2.0)

            val request = mockWebServer.takeRequest()
            assertThat(request.path).contains("/VisualCrossingWebServices/rest/services/timeline/42.8864,-78.8786/today/next2days")
            assertThat(request.path).contains("unitGroup=metric")
            assertThat(request.path).contains("include=hours")
            assertThat(request.path).contains("key=TESTKEY123456789012345678")
        }

    @Test
    fun `given unauthorized response - returns http failure 401`() =
        runTest {
            mockWebServer.enqueue(MockResponse().setResponseCode(401).setBody("Invalid API key"))

            val result =
                visualCrossingService.getForecastWeather(
                    location = "42.8864,-78.8786",
                    apiKey = "INVALIDKEY",
                )

            assertThat(result).isInstanceOf(ApiResult.Failure.HttpFailure::class.java)
            assertThat((result as ApiResult.Failure.HttpFailure).code)
                .isEqualTo(VisualCrossingService.ERROR_HTTP_UNAUTHORIZED)
        }
}
