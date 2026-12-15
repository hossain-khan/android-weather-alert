package dev.hossain.weatheralert.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory
import okhttp3.OkHttpClient
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Verifies that [NetworkBindings.provideOkHttpClient] is scoped to [AppScope].
 *
 * The client owns a dispatcher, a connection pool, and a `Cache` pointing at
 * `cacheDir/http_cache`. Multiple clients would mean multiple caches on one directory
 * (unsupported by OkHttp), duplicated threads/memory, and no connection reuse across
 * weather providers.
 */
@RunWith(RobolectricTestRunner::class)
class NetworkBindingsScopingTest {
    @Test
    fun `every consumer receives the same OkHttpClient instance`() {
        val graph =
            createGraphFactory<ClientScopingGraph.Factory>()
                .create(ApplicationProvider.getApplicationContext())

        assertThat(graph.openWeatherConsumer.client)
            .isSameInstanceAs(graph.tomorrowIoConsumer.client)
    }
}

@DependencyGraph(
    scope = AppScope::class,
    bindingContainers = [
        AppBindings::class,
        NetworkBindings::class,
        DatabaseBindings::class,
        WorkerBindings::class,
    ],
)
internal interface ClientScopingGraph {
    val openWeatherConsumer: OpenWeatherHttpConsumer
    val tomorrowIoConsumer: TomorrowIoHttpConsumer

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides context: Context,
        ): ClientScopingGraph
    }
}

internal class OpenWeatherHttpConsumer
    @Inject
    constructor(
        val client: OkHttpClient,
    )

internal class TomorrowIoHttpConsumer
    @Inject
    constructor(
        val client: OkHttpClient,
    )
