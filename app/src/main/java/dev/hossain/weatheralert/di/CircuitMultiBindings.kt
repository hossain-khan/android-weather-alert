package dev.hossain.weatheralert.di

import com.slack.circuit.foundation.Circuit
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.ui.Ui
import com.slack.circuit.serialization.CircuitSerializerRegistration
import com.slack.circuit.serialization.SerializableCircuitSaver
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Multibinds
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * Metro module that provides dependencies for the Circuit framework.
 */
@ContributesTo(AppScope::class)
interface CircuitMultiBindings {
    /**
     * Metro multi-binding method that provides a set of Presenter.Factory instances.
     */
    @Multibinds fun presenterFactories(): Set<Presenter.Factory>

    /**
     * Metro multi-binding method that provides a set of Ui.Factory instances.
     */
    @Multibinds fun viewFactories(): Set<Ui.Factory>

    /**
     * Metro multi-binding method that provides generated serializer registrations for
     * `@CircuitSerializable` screens and pop results.
     */
    @Multibinds(allowEmpty = true)
    fun circuitSerializerRegistrations(): Set<CircuitSerializerRegistration>

    /**
     * Provides a singleton instance of Circuit with presenter, ui, and serialization saver configured.
     */
    @SingleIn(AppScope::class)
    @Provides
    fun provideCircuit(
        presenterFactories: @JvmSuppressWildcards Set<Presenter.Factory>,
        uiFactories: @JvmSuppressWildcards Set<Ui.Factory>,
        serializerRegistrations: @JvmSuppressWildcards Set<CircuitSerializerRegistration>,
    ): Circuit =
        Circuit
            .Builder()
            .addPresenterFactories(presenterFactories)
            .addUiFactories(uiFactories)
            .setCircuitSaver(SerializableCircuitSaver(serializerRegistrations))
            .build()
}
