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

package ru.ldralighieri.corbind.material

import android.content.DialogInterface
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import com.google.android.material.datepicker.MaterialDatePicker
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

/**
 * Perform an action when the user cancels the [MaterialDatePicker] via back button or a touch
 * outside the view.
 *
 * *Note:* It is not called when the user clicks the cancel button. To add a listener for use when
 * the user clicks the cancel button, use `negativeClicks` extension instead.
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun <S> MaterialDatePicker<S>.cancels(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend () -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<Unit>(Dispatchers.Main.immediate, capacity) {
        for (ignored in channel) action()
    }

    val listener = listener(scope, events.corbindEventEmitter(scope))
    addOnCancelListener(listener)
    events.invokeOnCloseOnMain { removeOnCancelListener(listener) }
}

/**
 * Perform an action when the user cancels the [MaterialDatePicker] via back button or a touch
 * outside the view, in a new [CoroutineScope].
 *
 * *Note:* It is not called when the user clicks the cancel button. To add a listener for use when
 * the user clicks the cancel button, use `negativeClicks` extension instead.
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun <S> MaterialDatePicker<S>.cancels(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend () -> Unit,
) = coroutineScope {
    cancels(this, capacity, action)
}

/**
 * Create a channel which emits when the user cancels the [MaterialDatePicker] via back button or a
 * touch outside the view.
 *
 * *Note:* It is not called when the user clicks the cancel button. To add a listener for use when
 * the user clicks the cancel button, use `negativeClicks` extension instead.
 *
 * Example:
 *
 * ```
 * launch {
 *      materialDatePicker.cancels(scope)
 *          .consumeEach { /* handle cancel event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun <S> MaterialDatePicker<S>.cancels(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<Unit> = corbindReceiveChannel(scope, capacity) {
    val listener = listener(scope, corbindEventEmitter())
    addOnCancelListener(listener)
    awaitClose { removeOnCancelListener(listener) }
}

/**
 * Create a flow which emits when the user cancels the [MaterialDatePicker] via back button or a
 * touch outside the view.
 *
 * *Note:* It is not called when the user clicks the cancel button. To add a listener for use when
 * the user clicks the cancel button, use `negativeClicks` extension instead.
 *
 * Example:
 *
 * ```
 * materialDatePicker.cancels()
 *      .onEach { /* handle cancel event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun <S> MaterialDatePicker<S>.cancels(): Flow<Unit> = corbindCallbackFlow {
    val listener = listener(this, corbindEventEmitter())
    addOnCancelListener(listener)
    awaitClose { removeOnCancelListener(listener) }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (Unit) -> Boolean,
) = DialogInterface.OnCancelListener {
    if (scope.isActive) {
        val _ = emitter(Unit)
    }
}
