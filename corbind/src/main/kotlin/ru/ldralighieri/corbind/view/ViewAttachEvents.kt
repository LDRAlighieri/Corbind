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

package ru.ldralighieri.corbind.view

import android.view.View
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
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

sealed interface ViewAttachEvent {
    val view: View
}

data class ViewAttachAttachedEvent(
    override val view: View,
) : ViewAttachEvent

data class ViewAttachDetachedEvent(
    override val view: View,
) : ViewAttachEvent

/**
 * Perform an action on [attach and detach events][ViewAttachEvent] on [View].
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun View.attachEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (ViewAttachEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<ViewAttachEvent>(Dispatchers.Main.immediate, capacity) {
        for (event in channel) action(event)
    }

    val listener = listener(scope, events.corbindEventEmitter(scope))
    addOnAttachStateChangeListener(listener)
    events.invokeOnCloseOnMain { removeOnAttachStateChangeListener(listener) }
}

/**
 * Perform an action on [attach and detach events][ViewAttachEvent] on [View], in a new
 * [CoroutineScope].
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun View.attachEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (ViewAttachEvent) -> Unit,
) = coroutineScope {
    attachEvents(this, capacity, action)
}

/**
 * Create a channel of [attach and detach events][ViewAttachEvent] on [View].
 *
 * Examples:
 *
 * ```
 * // handle all events
 * launch {
 *      view.attachEvents(scope)
 *          .consumeEach { event ->
 *              when (event) {
 *                  is ViewAttachAttachedEvent -> { /* handle attach event */ }
 *                  is ViewAttachDetachedEvent -> { /* handle detach event */ }
 *              }
 *          }
 * }
 *
 * // handle one event
 * launch {
 *      view.attachEvents(scope)
 *          .filterIsInstance<ViewAttachAttachedEvent>()
 *          .consumeEach { /* handle attach event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun View.attachEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<ViewAttachEvent> = corbindReceiveChannel(scope, capacity) {
    val listener = listener(scope, corbindEventEmitter())
    addOnAttachStateChangeListener(listener)
    awaitClose { removeOnAttachStateChangeListener(listener) }
}

/**
 * Create a flow of [attach and detach events][ViewAttachEvent] on [View].
 *
 * Examples:
 *
 * ```
 * // handle all events
 * view.attachEvents()
 *      .onEach { event ->
 *          when (event) {
 *              is ViewAttachAttachedEvent -> { /* handle attach event */ }
 *              is ViewAttachDetachedEvent -> { /* handle detach event */ }
 *          }
 *      }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // handle one event
 * view.attachEvents()
 *      .filterIsInstance<ViewAttachAttachedEvent>()
 *      .onEach { /* handle attach event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun View.attachEvents(): Flow<ViewAttachEvent> = corbindCallbackFlow {
    val listener = listener(this, corbindEventEmitter())
    addOnAttachStateChangeListener(listener)
    awaitClose { removeOnAttachStateChangeListener(listener) }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (ViewAttachEvent) -> Boolean,
) = object : View.OnAttachStateChangeListener {

    override fun onViewAttachedToWindow(v: View) = onEvent(ViewAttachAttachedEvent(v))
    override fun onViewDetachedFromWindow(v: View) = onEvent(ViewAttachDetachedEvent(v))

    private fun onEvent(event: ViewAttachEvent) {
        if (scope.isActive) {
            val _ = emitter(event)
        }
    }
}
