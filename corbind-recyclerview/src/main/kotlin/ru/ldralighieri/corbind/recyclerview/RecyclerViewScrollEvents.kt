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

data class RecyclerViewScrollEvent(
    val view: RecyclerView,
    val dx: Int,
    val dy: Int,
)

/**
 * Perform an action on [scroll events][RecyclerViewScrollEvent] on [RecyclerView].
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun RecyclerView.scrollEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (RecyclerViewScrollEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<RecyclerViewScrollEvent>(Dispatchers.Main.immediate, capacity) {
        for (event in channel) action(event)
    }

    val scrollListener = listener(scope, events.corbindEventEmitter(scope))
    addOnScrollListener(scrollListener)
    events.invokeOnCloseOnMain { removeOnScrollListener(scrollListener) }
}

/**
 * Perform an action on [scroll events][RecyclerViewScrollEvent] on [RecyclerView], in a new
 * [CoroutineScope].
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun RecyclerView.scrollEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (RecyclerViewScrollEvent) -> Unit,
) = coroutineScope {
    scrollEvents(this, capacity, action)
}

/**
 * Create a channel of [scroll events][RecyclerViewScrollEvent] on [RecyclerView].
 *
 * Example:
 *
 * ```
 * launch {
 *      RecyclerView.scrollEvents(scope)
 *          .consumeEach { /* handle scroll event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun RecyclerView.scrollEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<RecyclerViewScrollEvent> = corbindReceiveChannel(scope, capacity) {
    val scrollListener = listener(scope, corbindEventEmitter())
    addOnScrollListener(scrollListener)
    awaitClose { removeOnScrollListener(scrollListener) }
}

/**
 * Create a flow of [scroll events][RecyclerViewScrollEvent] on [RecyclerView].
 *
 * Example:
 *
 * ```
 * recyclerView.scrollEvents()
 *      .onEach { /* handle scroll event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun RecyclerView.scrollEvents(): Flow<RecyclerViewScrollEvent> = corbindCallbackFlow {
    val scrollListener = listener(this, corbindEventEmitter())
    addOnScrollListener(scrollListener)
    awaitClose { removeOnScrollListener(scrollListener) }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (RecyclerViewScrollEvent) -> Boolean,
) = object : RecyclerView.OnScrollListener() {

    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
        if (scope.isActive) {
            val _ = emitter(RecyclerViewScrollEvent(recyclerView, dx, dy))
        }
    }
}
