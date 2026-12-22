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

import android.view.View
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.google.android.material.behavior.SwipeDismissBehavior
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
 * Perform an action on the dismiss events from [View] on [SwipeDismissBehavior].
 *
 * *Warning:* The created actor uses [SwipeDismissBehavior.setListener]. Only one actor can be used
 * at a time.
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun View.dismisses(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (View) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<View>(Dispatchers.Main.immediate, capacity) {
        for (view in channel) action(view)
    }

    val behavior = getBehavior(this)
    behavior.listener = listener(scope, events.corbindEventEmitter(scope))
    events.invokeOnCloseOnMain { behavior.setListener(null) }
}

/**
 * Perform an action on the dismiss events from [View] on [SwipeDismissBehavior], in a new
 * [CoroutineScope].
 *
 * *Warning:* The created actor uses [SwipeDismissBehavior.setListener]. Only one actor can be used
 * at a time.
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun View.dismisses(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (View) -> Unit,
) = coroutineScope {
    dismisses(this, capacity, action)
}

/**
 * Create a channel which emits the dismiss events from [View] on [SwipeDismissBehavior].
 *
 * *Warning:* The created channel uses [SwipeDismissBehavior.setListener]. Only one channel can be
 * used at a time.
 *
 * ```
 * launch {
 *      swipeDismissView.dismisses(scope)
 *          .consumeEach { /* handle dismiss */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun View.dismisses(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<View> = corbindReceiveChannel(scope, capacity) {
    val behavior = getBehavior(this@dismisses)
    behavior.listener = listener(scope, corbindEventEmitter())
    awaitClose { behavior.setListener(null) }
}

/**
 * Create a flow which emits the dismiss events from [View] on [SwipeDismissBehavior].
 *
 * *Warning:* The created flow uses [SwipeDismissBehavior.setListener]. Only one flow can be used at
 * a time.
 *
 * Example:
 *
 * ```
 * swipeDismissView.dismisses()
 *      .onEach { /* handle dismiss */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun View.dismisses(): Flow<View> = corbindCallbackFlow {
    val behavior = getBehavior(this@dismisses)
    behavior.listener = listener(this, corbindEventEmitter())
    awaitClose { behavior.setListener(null) }
}

@CheckResult
private fun getBehavior(view: View): SwipeDismissBehavior<*> {
    val params = view.layoutParams as? CoordinatorLayout.LayoutParams
        ?: throw IllegalArgumentException("The view is not in a Coordinator Layout.")
    return params.behavior as SwipeDismissBehavior<*>?
        ?: throw IllegalStateException("There's no behavior set on this view.")
}

@CheckResult
private fun listener(
    scope: CoroutineScope,
    emitter: (View) -> Boolean,
) = object : SwipeDismissBehavior.OnDismissListener {

    override fun onDismiss(view: View) {
        if (scope.isActive) {
            val _ = emitter(view)
        }
    }

    override fun onDragStateChanged(state: Int) = Unit
}
