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

package ru.ldralighieri.corbind.app

import android.app.DatePickerDialog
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import ru.ldralighieri.corbind.internal.checkMainThread
import ru.ldralighieri.corbind.internal.corbindCallbackFlow
import ru.ldralighieri.corbind.internal.corbindEventEmitter
import ru.ldralighieri.corbind.internal.corbindReceiveChannel
import ru.ldralighieri.corbind.internal.invokeOnCloseOnMain

data class DatePickerDialogSetEvent(
    val view: DatePicker,
    val year: Int,
    val monthOfYear: Int,
    val dayOfMonth: Int,
)

/**
 * Perform an action on [date set events][DatePickerDialogSetEvent] on [DatePickerDialog].
 *
 * *Warning:* The created actor uses [DatePickerDialog.setOnDateSetListener]. Only one actor can be
 * used at a time.
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@RequiresApi(Build.VERSION_CODES.N)
@MainThread
fun DatePickerDialog.dateSetEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (DatePickerDialogSetEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<DatePickerDialogSetEvent>(Dispatchers.Main.immediate, capacity) {
        for (event in channel) action(event)
    }

    setOnDateSetListener(listener(scope, events.corbindEventEmitter(scope)))
    events.invokeOnCloseOnMain { setOnDateSetListener(null) }
}

/**
 * Perform an action on [date set events][DatePickerDialogSetEvent] on [DatePickerDialog], in a new
 * [CoroutineScope].
 *
 * *Warning:* The created actor uses [DatePickerDialog.setOnDateSetListener]. Only one actor can be
 * used at a time.
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@RequiresApi(Build.VERSION_CODES.N)
@MainThread
suspend fun DatePickerDialog.dateSetEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (DatePickerDialogSetEvent) -> Unit,
) = coroutineScope {
    dateSetEvents(this, capacity, action)
}

/**
 * Create a channel that emits [date set events][DatePickerDialogSetEvent] on
 * [DatePickerDialog].
 *
 * *Warning:* The created channel uses [DatePickerDialog.setOnDateSetListener]. Only one channel can
 * be used at a time.
 *
 * Example:
 *
 * ```
 * launch {
 *      datePickerDialog.dateSetEvents(scope)
 *          .consumeEach { /* handle date set event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@RequiresApi(Build.VERSION_CODES.N)
@CheckResult
fun DatePickerDialog.dateSetEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<DatePickerDialogSetEvent> = corbindReceiveChannel(scope, capacity) {
    setOnDateSetListener(listener(scope, corbindEventEmitter()))
    awaitClose { setOnDateSetListener(null) }
}

/**
 * Create a flow that emits [date set events][DatePickerDialogSetEvent] on [DatePickerDialog].
 *
 * *Warning:* The created flow uses [DatePickerDialog.setOnDateSetListener]. Only one flow can be
 * used at a time.
 *
 * Example:
 *
 * ```
 * datePickerDialog.dateSetEvents()
 *      .onEach { /* handle date set event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@RequiresApi(Build.VERSION_CODES.N)
@CheckResult
fun DatePickerDialog.dateSetEvents(): Flow<DatePickerDialogSetEvent> = corbindCallbackFlow {
    setOnDateSetListener(listener(this, corbindEventEmitter()))
    awaitClose { setOnDateSetListener(null) }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (DatePickerDialogSetEvent) -> Boolean,
) = DatePickerDialog.OnDateSetListener { view, year, month, dayOfMonth ->
    if (scope.isActive) {
        val _ = emitter(DatePickerDialogSetEvent(view, year, month, dayOfMonth))
    }
}
