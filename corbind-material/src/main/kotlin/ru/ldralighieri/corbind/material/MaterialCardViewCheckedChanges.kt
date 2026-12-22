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

import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import com.google.android.material.card.MaterialCardView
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

/**
 * Perform an action on [MaterialCardView] checked state changes.
 *
 * *Warning:* Requires a checkable [MaterialCardView]; otherwise throws [IllegalStateException].
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun MaterialCardView.checkedChanges(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (Boolean) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<Boolean>(Dispatchers.Main.immediate, capacity) {
        for (checked in channel) action(checked)
    }

    checkCheckableState(this)
    val _ = events.corbindEventEmitter(scope)(isChecked)
    val listener = listener(scope, events.corbindEventEmitter(scope))
    setOnCheckedChangeListener(listener)
    events.invokeOnCloseOnMain { setOnCheckedChangeListener(null) }
}

/**
 * Perform an action on [MaterialCardView] checked state changes, in a new [CoroutineScope].
 *
 * *Warning:* Requires a checkable [MaterialCardView]; otherwise throws [IllegalStateException].
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun MaterialCardView.checkedChanges(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (Boolean) -> Unit,
) = coroutineScope {
    checkedChanges(this, capacity, action)
}

/**
 * Create a channel that emits [MaterialCardView] checked state changes.
 *
 * *Warning:* Requires a checkable [MaterialCardView]; otherwise throws [IllegalStateException].
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Example:
 *
 * ```
 * launch {
 *      materialCardView.checkedChanges(scope)
 *          .consumeEach { /* handle check change */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun MaterialCardView.checkedChanges(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<Boolean> = corbindReceiveChannel(scope, capacity) {
    checkCheckableState(this@checkedChanges)
    sendInitialValue(isChecked)
    val listener = listener(scope, corbindEventEmitter())
    setOnCheckedChangeListener(listener)
    awaitClose { setOnCheckedChangeListener(null) }
}

/**
 * Create a flow that emits [MaterialCardView] checked state changes.
 *
 * *Warning:* Requires a checkable [MaterialCardView]; otherwise throws [IllegalStateException].
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Examples:
 *
 * ```
 * // handle initial value
 * materialCardView.checkedChanges()
 *      .onEach { /* handle check change */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // drop initial value
 * materialCardView.checkedChanges()
 *      .dropInitialValue()
 *      .onEach { /* handle check change */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun MaterialCardView.checkedChanges(): InitialValueFlow<Boolean> = corbindCallbackFlow {
    checkCheckableState(this@checkedChanges)
    val emitter = initialValueFlowEmitter()
    setOnCheckedChangeListener(listener(this, emitter))
    emitter.sendInitialValue(isChecked)
    awaitClose { setOnCheckedChangeListener(null) }
}.asInitialValueFlow()

private fun checkCheckableState(card: MaterialCardView) {
    check(card.isCheckable) { "The MaterialCardView is not checkable." }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (Boolean) -> Boolean,
) = MaterialCardView.OnCheckedChangeListener { _, isChecked ->
    if (scope.isActive) {
        val _ = emitter(isChecked)
    }
}
