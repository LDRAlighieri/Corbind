/*
 * Copyright 2019 Vladimir Raupov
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

package ru.ldralighieri.corbind.widget

import android.os.Build
import android.widget.DatePicker
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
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

data class DateChangedEvent(
    val view: DatePicker,
    val year: Int,
    val monthOfYear: Int,
    val dayOfMonth: Int,
)

/**
 * Perform an action on [date changed events][DateChangedEvent] on [DatePicker].
 *
 * *Warning:* The created actor uses [DatePicker.setOnDateChangedListener]. Only one actor can be
 * used at a time.
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@RequiresApi(Build.VERSION_CODES.O)
@MainThread
fun DatePicker.dateChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (DateChangedEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<DateChangedEvent>(Dispatchers.Main.immediate, capacity) {
        for (event in channel) action(event)
    }

    val _ = events.corbindEventEmitter(scope)(DateChangedEvent(this, year, month, dayOfMonth))
    setOnDateChangedListener(listener(scope, events.corbindEventEmitter(scope)))
    events.invokeOnCloseOnMain { setOnDateChangedListener(null) }
}

/**
 * Perform an action on [date changed events][DateChangedEvent] on [DatePicker], in a new
 * [CoroutineScope].
 *
 * *Warning:* The created actor uses [DatePicker.setOnDateChangedListener]. Only one actor can be
 * used at a time.
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@RequiresApi(Build.VERSION_CODES.O)
@MainThread
suspend fun DatePicker.dateChangeEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (DateChangedEvent) -> Unit,
) = coroutineScope {
    dateChangeEvents(this, capacity, action)
}

/**
 * Create a channel that emits [date changed events][DateChangedEvent] on [DatePicker].
 *
 * *Warning:* The created channel uses [DatePicker.setOnDateChangedListener]. Only one channel can
 * be used at a time.
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Example:
 *
 * ```
 * launch {
 *      datePicker.dateChangeEvents(scope)
 *          .consumeEach { /* handle date changed event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@RequiresApi(Build.VERSION_CODES.O)
@CheckResult
fun DatePicker.dateChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<DateChangedEvent> = corbindReceiveChannel(scope, capacity) {
    sendInitialValue(DateChangedEvent(this@dateChangeEvents, year, month, dayOfMonth))
    setOnDateChangedListener(listener(scope, corbindEventEmitter()))
    awaitClose { setOnDateChangedListener(null) }
}

/**
 * Create a flow that emits [date changed events][DateChangedEvent] on [DatePicker].
 *
 * *Warning:* The created flow uses [DatePicker.setOnDateChangedListener]. Only one flow can be used
 * at a time.
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Examples:
 *
 * ```
 * // handle initial value
 * datePicker.dateChangeEvents()
 *      .onEach { /* handle date changed event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // drop initial value
 * datePicker.dateChangeEvents()
 *      .dropInitialValue()
 *      .onEach { /* handle date changed event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@RequiresApi(Build.VERSION_CODES.O)
@CheckResult
fun DatePicker.dateChangeEvents(): InitialValueFlow<DateChangedEvent> = corbindCallbackFlow {
    val emitter = initialValueFlowEmitter()
    setOnDateChangedListener(listener(this, emitter))
    emitter.sendInitialValue(DateChangedEvent(view = this@dateChangeEvents, year, month, dayOfMonth))
    awaitClose { setOnDateChangedListener(null) }
}.asInitialValueFlow()

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (DateChangedEvent) -> Boolean,
) = DatePicker.OnDateChangedListener { view, year, monthOfYear, dayOfMonth ->
    if (scope.isActive) {
        val _ = emitter(DateChangedEvent(view, year, monthOfYear, dayOfMonth))
    }
}
