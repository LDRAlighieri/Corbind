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

package ru.ldralighieri.corbind.navigation

import android.os.Bundle
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import androidx.navigation.NavController
import androidx.navigation.NavDestination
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

data class NavControllerOnDestinationChangeEvent(
    val controller: NavController,
    val destination: NavDestination,
    val arguments: Bundle?,
)

/**
 * Perform an action on [destination change events][NavControllerOnDestinationChangeEvent] on
 * [NavController].
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun NavController.destinationChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (NavControllerOnDestinationChangeEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope
        .actor<NavControllerOnDestinationChangeEvent>(Dispatchers.Main.immediate, capacity) {
            for (event in channel) action(event)
        }

    val listener = listener(scope, events.corbindEventEmitter(scope))
    addOnDestinationChangedListener(listener)
    events.invokeOnCloseOnMain { removeOnDestinationChangedListener(listener) }
}

/**
 * Perform an action on [destination change events][NavControllerOnDestinationChangeEvent] on
 * [NavController], in a new [CoroutineScope].
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun NavController.destinationChangeEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (NavControllerOnDestinationChangeEvent) -> Unit,
) = coroutineScope {
    destinationChangeEvents(this, capacity, action)
}

/**
 * Create a channel of [destination change events][NavControllerOnDestinationChangeEvent] on
 * [NavController].
 *
 * Example:
 *
 * ```
 * launch {
 *      navController.destinationChangeEvents(scope)
 *          .consumeEach { /* handle destination change event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun NavController.destinationChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<NavControllerOnDestinationChangeEvent> = corbindReceiveChannel(scope, capacity) {
    val listener = listener(scope, corbindEventEmitter())
    addOnDestinationChangedListener(listener)
    awaitClose { removeOnDestinationChangedListener(listener) }
}

/**
 * Create a flow of [destination change events][NavControllerOnDestinationChangeEvent] on
 * [NavController].
 *
 * Example:
 *
 * ```
 * navController.destinationChangeEvents()
 *      .onEach { /* handle destination change event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun NavController.destinationChangeEvents(): Flow<NavControllerOnDestinationChangeEvent> = corbindCallbackFlow {
    val listener = listener(this, corbindEventEmitter())
    addOnDestinationChangedListener(listener)
    awaitClose { removeOnDestinationChangedListener(listener) }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (NavControllerOnDestinationChangeEvent) -> Boolean,
) = NavController.OnDestinationChangedListener { controller, destination, arguments ->
    if (scope.isActive) {
        val _ = emitter(NavControllerOnDestinationChangeEvent(controller, destination, arguments))
    }
}
