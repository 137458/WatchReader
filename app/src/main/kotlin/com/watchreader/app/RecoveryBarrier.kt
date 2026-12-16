package com.watchreader.app

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

class RecoveryBarrier(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    recover: suspend () -> Unit
) {
    private val recovery = scope.async(dispatcher) { recover() }

    suspend fun <T> runAfterRecovery(action: suspend () -> T): T {
        recovery.await()
        return action()
    }
}
