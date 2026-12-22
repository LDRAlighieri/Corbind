/*
 * Copyright 2020 Vladimir Raupov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ru.ldralighieri.corbind.material

import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import com.google.android.material.slider.Slider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.actor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import ru.ldralighieri.corbind.InitialValueFlow
import ru.ldralighieri.corbind.internal.asInitialValueFlow
import ru.ldralighieri.corbind.internal.checkMainThread
import ru.ldralighieri.corbind.internal.corbindCallbackFlow
import ru.ldralighieri.corbind.internal.corbindEventEmitter
import ru.ldralighieri.corbind.internal.corbindReceiveChannel
import ru.ldralighieri.corbind.internal.initialValueFlowEmitter
import ru.ldralighieri.corbind.internal.invokeOnCloseOnMain
import ru.ldralighieri.corbind.internal.sendInitialValue

data class SliderChangeEvent(
    val view: Slider,
    val value: Float,
    val previousValue: Float,
    val fromUser: Boolean,
)

/**
 * Perform an action on [value change events][SliderChangeEvent] on [Slider].
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun Slider.valueChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (SliderChangeEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<SliderChangeEvent>(Dispatchers.Main.immediate, capacity) {
        for (event in channel) action(event)
    }

    val event = initialValue(this@valueChangeEvents).also { val _ = events.corbindEventEmitter(scope)(it) }
    val listener = listener(scope, events.corbindEventEmitter(scope)).apply { previousValue = event.previousValue }
    addOnChangeListener(listener)
    events.invokeOnCloseOnMain { removeOnChangeListener(listener) }
}

/**
 * Perform an action on [value change events][SliderChangeEvent] on [Slider], in a new
 * [CoroutineScope].
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun Slider.valueChangeEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (SliderChangeEvent) -> Unit,
) = coroutineScope {
    valueChangeEvents(this, capacity, action)
}

/**
 * Create a channel of [value change events][SliderChangeEvent] on [Slider].
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Example:
 *
 * ```
 * launch {
 *      slider.valueChangeEvents(scope)
 *          .consumeEach { /* handle value change event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun Slider.valueChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<SliderChangeEvent> = corbindReceiveChannel(scope, capacity) {
    val event = initialValue(this@valueChangeEvents).also(::sendInitialValue)
    val listener = listener(scope, corbindEventEmitter()).apply { previousValue = event.previousValue }
    addOnChangeListener(listener)
    awaitClose { removeOnChangeListener(listener) }
}

/**
 * Create a flow of the [value change events][SliderChangeEvent] on [Slider].
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Examples:
 *
 * ```
 * // handle initial value
 * slider.valueChangeEvents()
 *      .onEach { /* handle value change event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // drop initial value
 * slider.valueChangeEvents()
 *      .dropInitialValue()
 *      .onEach { /* handle value change event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun Slider.valueChangeEvents(): InitialValueFlow<SliderChangeEvent> = corbindCallbackFlow {
    val emitter = initialValueFlowEmitter()
    val listener = listener(this, emitter).apply {
        previousValue = this@valueChangeEvents.value
    }
    addOnChangeListener(listener)
    val event = initialValue(this@valueChangeEvents)
    listener.previousValue = event.previousValue
    emitter.sendInitialValue(event)
    awaitClose { removeOnChangeListener(listener) }
}.asInitialValueFlow()

@CheckResult
private fun initialValue(slider: Slider): SliderChangeEvent {
    val value = slider.value
    return SliderChangeEvent(slider, value, value, false)
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (SliderChangeEvent) -> Boolean,
) = object : Slider.OnChangeListener {

    var previousValue: Float = Float.NaN
    override fun onValueChange(slider: Slider, value: Float, fromUser: Boolean) {
        if (scope.isActive) {
            val event = SliderChangeEvent(slider, value, previousValue, fromUser)
            previousValue = value
            val _ = emitter(event)
        }
    }
}
