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

import android.text.Editable
import android.text.TextWatcher
import android.widget.TextView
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

data class TextViewAfterTextChangeEvent(
    val view: TextView,
    val editable: Editable?,
)

/**
 * Perform an action on [after text change events][TextViewAfterTextChangeEvent] for [TextView].
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
fun TextView.afterTextChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (TextViewAfterTextChangeEvent) -> Unit,
) {
    checkMainThread()
    if (!scope.isActive) return

    val events = scope.actor<TextViewAfterTextChangeEvent>(Dispatchers.Main.immediate, capacity) {
        for (event in channel) action(event)
    }

    val _ = events.corbindEventEmitter(scope)(initialValue(this))
    val listener = listener(scope, this, events.corbindEventEmitter(scope))
    addTextChangedListener(listener)
    events.invokeOnCloseOnMain { removeTextChangedListener(listener) }
}

/**
 * Perform an action on [after text change events][TextViewAfterTextChangeEvent] for [TextView], in a new
 * [CoroutineScope].
 *
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 * @param action An action to perform
 */
@MainThread
suspend fun TextView.afterTextChangeEvents(
    capacity: Int = Channel.RENDEZVOUS,
    action: suspend (TextViewAfterTextChangeEvent) -> Unit,
) = coroutineScope {
    afterTextChangeEvents(this, capacity, action)
}

/**
 * Create a channel of [after text change events][TextViewAfterTextChangeEvent] for [TextView].
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Example:
 *
 * ```
 * launch {
 *      textView.afterTextChangeEvents(scope)
 *          .consumeEach { /* handle after text change event */ }
 * }
 * ```
 *
 * @param scope Coroutine scope that owns the binding
 * @param capacity Capacity of the channel's buffer (no buffer by default). With suspending overflow,
 * events wait for delivery without blocking the Android callback thread.
 */
@CheckResult
fun TextView.afterTextChangeEvents(
    scope: CoroutineScope,
    capacity: Int = Channel.RENDEZVOUS,
): ReceiveChannel<TextViewAfterTextChangeEvent> = corbindReceiveChannel(scope, capacity) {
    sendInitialValue(initialValue(this@afterTextChangeEvents))
    val listener = listener(scope, this@afterTextChangeEvents, corbindEventEmitter())
    addTextChangedListener(listener)
    awaitClose { removeTextChangedListener(listener) }
}

/**
 * Create a flow of [after text change events][TextViewAfterTextChangeEvent] for [TextView].
 *
 * *Note:* An initial value is emitted before subsequent events.
 *
 * Examples:
 *
 * ```
 * // handle initial value
 * textView.afterTextChangeEvents()
 *      .onEach { /* handle after text change event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 *
 * // drop initial value
 * textView.afterTextChangeEvents()
 *      .dropInitialValue()
 *      .onEach { /* handle after text change event */ }
 *      .flowWithLifecycle(lifecycle)
 *      .launchIn(lifecycleScope) // lifecycle-runtime-ktx
 * ```
 */
@CheckResult
fun TextView.afterTextChangeEvents(): InitialValueFlow<TextViewAfterTextChangeEvent> = corbindCallbackFlow {
    val emitter = initialValueFlowEmitter()
    val listener = listener(this, this@afterTextChangeEvents, emitter)
    addTextChangedListener(listener)
    emitter.sendInitialValue(initialValue(textView = this@afterTextChangeEvents))
    awaitClose { removeTextChangedListener(listener) }
}.asInitialValueFlow()

@CheckResult
private fun initialValue(textView: TextView): TextViewAfterTextChangeEvent = TextViewAfterTextChangeEvent(textView, textView.editableText)

@CheckResult
private fun listener(
    scope: CoroutineScope,
    textView: TextView,
    emitter: (TextViewAfterTextChangeEvent) -> Boolean,
) = object : TextWatcher {

    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
    override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit

    override fun afterTextChanged(s: Editable) {
        if (scope.isActive) {
            val _ = emitter(TextViewAfterTextChangeEvent(textView, s))
        }
    }
}
