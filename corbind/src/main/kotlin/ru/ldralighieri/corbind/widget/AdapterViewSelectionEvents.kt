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

import android.view.View
import android.widget.Adapter
import android.widget.AdapterView
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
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

sealed interface AdapterViewSelectionEvent {
    val view: AdapterView<*>
}

data class AdapterViewItemSelectionEvent(
    override val view: AdapterView<*>,
    val selectedView: View?,
    val position: Int,
    val id: Long,
) : AdapterViewSelectionEvent

data class AdapterViewNothingSelectionEvent(
    override val view: AdapterView<*>,
) : AdapterViewSelectionEvent

/**
 * Perform an action on [selection events][AdapterViewSelectionEvent] for [AdapterView].
 *
 * *Warning:* The created actor uses [AdapterView.setOnItemSelectedListener]. Only one actor can be
 * used at a time.
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun <T : Adapter> AdapterView<T>.selectionEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (AdapterViewSelectionEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<AdapterViewSelectionEvent>(Dispatchers.Main.immediate, capacity) {
        for (event in channel) action(event)
    }

    val _ = events.corbindEventEmitter(scope)(initialValue(this))
    onItemSelectedListener = listener(scope, events.corbindEventEmitter(scope))
    events.invokeOnCloseOnMain { onItemSelectedListener = null }
}

/**
 * Perform an action on [selection events][AdapterViewSelectionEvent] for [AdapterView], in a new
 * [CoroutineScope].
 *
 * *Warning:* The created actor uses [AdapterView.setOnItemSelectedListener]. Only one actor can be
 * used at a time.
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun <T : Adapter> AdapterView<T>.selectionEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (AdapterViewSelectionEvent) -> Unit,
) = coroutineScope {
    selectionEvents(this, capacity, action)
}

/**
 * Create a channel of [selection events][AdapterViewSelectionEvent] for [AdapterView].
 *
 * *Warning:* The created channel uses [AdapterView.setOnItemSelectedListener]. Only one channel can
 * be used at a time.
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Examples:
 *
 * ```
 * // handle all events
 * launch {
 *      adapterView.selectionEvents(scope)
 *          .consumeEach { event ->
 *              when (event) {
 *                  is AdapterViewItemSelectionEvent -> { /* handle item selection event */ }
 *                  is AdapterViewNothingSelectionEvent -> { /* handle nothing selection event */ }
 *              }
 *          }
 * }
 *
 * // handle one event
 * launch {
 *      adapterView.selectionEvents(scope)
 *          .filterIsInstance<AdapterViewItemSelectionEvent>()
 *          .consumeEach { /* handle item selection event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun <T : Adapter> AdapterView<T>.selectionEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<AdapterViewSelectionEvent> = corbindReceiveChannel(scope, capacity) {
    sendInitialValue(initialValue(this@selectionEvents))
    onItemSelectedListener = listener(scope, corbindEventEmitter())
    awaitClose { onItemSelectedListener = null }
}

/**
 * Create a flow of [selection events][AdapterViewSelectionEvent] for [AdapterView].
 *
 * *Warning:* The created flow uses [AdapterView.setOnItemSelectedListener]. Only one flow can be
 * used at a time.
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Examples:
 *
 * ```
 * // handle all events
 * adapterView.selectionEvents()
 *      .onEach { event ->
 *          when (event) {
 *              is AdapterViewItemSelectionEvent -> { /* handle item selection event */ }
 *              is AdapterViewNothingSelectionEvent -> { /* handle nothing selection event */ }
 *          }
 *      }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // handle one event
 * adapterView.selectionEvents()
 *      .filterIsInstance<AdapterViewItemSelectionEvent>()
 *      .onEach { /* handle item selection event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // drop initial value
 * adapterView.selectionEvents()
 *      .dropInitialValue()
 *      .onEach { /* handle selection event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun <T : Adapter> AdapterView<T>.selectionEvents(): InitialValueFlow<AdapterViewSelectionEvent> = corbindCallbackFlow {
    val emitter = initialValueFlowEmitter()
    onItemSelectedListener = listener(this, emitter)
    emitter.sendInitialValue(initialValue(adapterView = this@selectionEvents))
    awaitClose { onItemSelectedListener = null }
}.asInitialValueFlow()

@CheckResult
private fun <T : Adapter> initialValue(adapterView: AdapterView<T>): AdapterViewSelectionEvent = if (adapterView.selectedItemPosition == AdapterView.INVALID_POSITION) {
    AdapterViewNothingSelectionEvent(adapterView)
} else {
    AdapterViewItemSelectionEvent(
        view = adapterView,
        selectedView = adapterView.selectedView,
        position = adapterView.selectedItemPosition,
        id = adapterView.selectedItemId,
    )
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (AdapterViewSelectionEvent) -> Boolean,
) = object : AdapterView.OnItemSelectedListener {

    override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
        onEvent(AdapterViewItemSelectionEvent(parent, view, position, id))
    }

    override fun onNothingSelected(parent: AdapterView<*>) {
        onEvent(AdapterViewNothingSelectionEvent(parent))
    }

    private fun onEvent(event: AdapterViewSelectionEvent) {
        if (scope.isActive) {
            val _ = emitter(event)
        }
    }
}
