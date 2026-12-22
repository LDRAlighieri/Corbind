/*
 * Copyright 2023 Vladimir Raupov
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

import android.graphics.RectF
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import com.google.android.material.carousel.MaskableFrameLayout
import com.google.android.material.carousel.OnMaskChangedListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.actor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import ru.ldralighieri.corbind.internal.checkMainThread
import ru.ldralighieri.corbind.internal.corbindCallbackFlow
import ru.ldralighieri.corbind.internal.corbindEventEmitter
import ru.ldralighieri.corbind.internal.corbindReceiveChannel
import ru.ldralighieri.corbind.internal.invokeOnCloseOnMain

/**
 * Perform an action when a [MaskableFrameLayout] mask rectangle changes.
 *
 * *Warning:* The created actor uses [OnMaskChangedListener]. Only one actor can be used at a time.
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun MaskableFrameLayout.maskChanges(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (RectF) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<RectF>(Dispatchers.Main.immediate, capacity) {
        for (changes in channel) action(changes)
    }

    setOnMaskChangedListener(listener(scope, events.corbindEventEmitter(scope)))
    events.invokeOnCloseOnMain { setOnMaskChangedListener(null) }
}

/**
 * Perform an action when a [MaskableFrameLayout] mask rectangle changes, in a new
 * [CoroutineScope].
 *
 * *Warning:* The created actor uses [OnMaskChangedListener]. Only one actor can be used at a time.
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun MaskableFrameLayout.maskChanges(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (RectF) -> Unit,
) = coroutineScope {
    maskChanges(this, capacity, action)
}

/**
 * Create a channel that emits changes to a [MaskableFrameLayout] mask rectangle.
 *
 * *Warning:* The created channel uses [OnMaskChangedListener]. Only one channel can be used at a
 * time.
 *
 * Examples:
 *
 * ```
 * launch {
 *      (viewHolder.itemView as MaskableFrameLayout).maskChanges(scope)
 *          .consumeEach { /* handle mask change */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun MaskableFrameLayout.maskChanges(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<RectF> = corbindReceiveChannel(scope, capacity) {
    setOnMaskChangedListener(listener(scope, corbindEventEmitter()))
    awaitClose { setOnMaskChangedListener(null) }
}

/**
 * Create a flow that emits changes to a [MaskableFrameLayout] mask rectangle.
 *
 * *Warning:* The created flow uses [OnMaskChangedListener]. Only one flow can be used at a time.
 *
 * Examples:
 *
 * ```
 * (viewHolder.itemView as MaskableFrameLayout).maskChanges()
 *      .onEach { /* handle mask change */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(scope)
 * ```
 */
@CheckResult
fun MaskableFrameLayout.maskChanges() = corbindCallbackFlow {
    setOnMaskChangedListener(listener(this, corbindEventEmitter()))
    awaitClose { setOnMaskChangedListener(null) }
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (RectF) -> Boolean,
) = OnMaskChangedListener { maskRect ->
    if (scope.isActive) {
        val _ = emitter(maskRect)
    }
}
