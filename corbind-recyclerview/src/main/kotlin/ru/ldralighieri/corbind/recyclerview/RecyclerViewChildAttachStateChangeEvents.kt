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

package ru.ldralighieri.corbind.recyclerview

import android.view.View
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import androidx.recyclerview.widget.RecyclerView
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

sealed interface RecyclerViewChildAttachStateChangeEvent {
    val view: RecyclerView
    val child: View
}

data class RecyclerViewChildAttachEvent(
    override val view: RecyclerView,
    override val child: View,
) : RecyclerViewChildAttachStateChangeEvent

data class RecyclerViewChildDetachEvent(
    override val view: RecyclerView,
    override val child: View,
) : RecyclerViewChildAttachStateChangeEvent

/**
 * Perform an action on [child attach state change events][RecyclerViewChildAttachStateChangeEvent]
 * on [RecyclerView].
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun RecyclerView.childAttachStateChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (RecyclerViewChildAttachStateChangeEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<RecyclerViewChildAttachStateChangeEvent>(
        Dispatchers.Main.immediate,
        capacity,
    ) {
        for (event in channel) action(event)
    }

    val listener = listener(scope, this, events.corbindEventEmitter(scope))
    addOnChildAttachStateChangeListener(listener)
    events.invokeOnCloseOnMain { removeOnChildAttachStateChangeListener(listener) }
}

/**
 * Perform an action on [child attach state change events][RecyclerViewChildAttachStateChangeEvent]
 * on [RecyclerView], in a new [CoroutineScope].
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun RecyclerView.childAttachStateChangeEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (RecyclerViewChildAttachStateChangeEvent) -> Unit,
) = coroutineScope {
    childAttachStateChangeEvents(this, capacity, action)
}

/**
 * Create a channel of [child attach state change events][RecyclerViewChildAttachStateChangeEvent]
 * on [RecyclerView].
 *
 * Examples:
 *
 * ```
 * // handle all events
 * launch {
 *      recyclerView.childAttachStateChangeEvents(scope)
 *          .consumeEach { event ->
 *              when (event) {
 *                  is RecyclerViewChildAttachEvent -> { /* handle child attach event */ }
 *                  is RecyclerViewChildDetachEvent -> { /* handle child detach event */ }
 *              }
 *          }
 * }
 *
 * // handle one event
 * launch {
 *      recyclerView.childAttachStateChangeEvents(scope)
 *          .filterIsInstance<RecyclerViewChildAttachEvent>()
 *          .consumeEach { /* handle child attach event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun RecyclerView.childAttachStateChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<RecyclerViewChildAttachStateChangeEvent> = corbindReceiveChannel(scope, capacity) {
    val listener = listener(scope, this@childAttachStateChangeEvents, corbindEventEmitter())
    addOnChildAttachStateChangeListener(listener)
    awaitClose { removeOnChildAttachStateChangeListener(listener) }
}

/**
 * Create a flow of [child attach state change events][RecyclerViewChildAttachStateChangeEvent] on
 * [RecyclerView].
 *
 * Examples:
 *
 * ```
 * // handle all events
 * recyclerView.childAttachStateChangeEvents()
 *      .onEach { event ->
 *          when (event) {
 *              is RecyclerViewChildAttachEvent -> { /* handle child attach event */ }
 *              is RecyclerViewChildDetachEvent -> { /* handle child detach event */ }
 *          }
 *      }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // handle one event
 * recyclerView.childAttachStateChangeEvents()
 *      .filterIsInstance<RecyclerViewChildAttachEvent>()
 *      .onEach { /* handle child attach event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun RecyclerView.childAttachStateChangeEvents(): Flow<RecyclerViewChildAttachStateChangeEvent> = corbindCallbackFlow {
    val listener = listener(this, this@childAttachStateChangeEvents, corbindEventEmitter())
    addOnChildAttachStateChangeListener(listener)
    awaitClose { removeOnChildAttachStateChangeListener(listener) }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    recyclerView: RecyclerView,
    emitter: (RecyclerViewChildAttachStateChangeEvent) -> Boolean,
) = object : RecyclerView.OnChildAttachStateChangeListener {

    override fun onChildViewAttachedToWindow(childView: View) {
        onEvent(RecyclerViewChildAttachEvent(recyclerView, childView))
    }

    override fun onChildViewDetachedFromWindow(childView: View) {
        onEvent(RecyclerViewChildDetachEvent(recyclerView, childView))
    }

    private fun onEvent(event: RecyclerViewChildAttachStateChangeEvent) {
        if (scope.isActive) {
            val _ = emitter(event)
        }
    }
}
