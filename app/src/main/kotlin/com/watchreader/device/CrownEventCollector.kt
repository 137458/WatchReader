package com.watchreader.device

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.supervisorScope

object CrownEventCollector {
    suspend fun <T> collect(events: Flow<T>, handle: suspend (T) -> Unit) = supervisorScope {
        events.collect { event ->
            val mutation = async { handle(event) }
            try {
                mutation.await()
            } catch (cancelled: CancellationException) {
                if (!currentCoroutineContext().isActive) throw cancelled
            }
        }
    }
}
