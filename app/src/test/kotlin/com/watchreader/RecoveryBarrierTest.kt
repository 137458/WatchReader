package com.watchreader

import com.watchreader.app.RecoveryBarrier
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryBarrierTest {
    @Test fun storageActionWaitsUntilStartupRecoveryCompletes() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var actionRan = false
        val barrier = RecoveryBarrier(scope, Dispatchers.Unconfined) {
            started.complete(Unit)
            finish.await()
        }

        try {
            val action = async(Dispatchers.Unconfined) {
                barrier.runAfterRecovery { actionRan = true }
            }
            started.await()
            assertFalse("storage action ran while recovery was still deleting staging", actionRan)

            finish.complete(Unit)
            action.await()
            assertTrue(actionRan)
        } finally {
            finish.complete(Unit)
            scope.cancel()
        }
    }

    @Test fun failedRecoveryPreventsStorageActionAndPropagatesCause() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val failure = IOException("recovery failed")
        var actionRan = false
        val barrier = RecoveryBarrier(scope, Dispatchers.Unconfined) { throw failure }

        try {
            val actual = runCatching {
                barrier.runAfterRecovery { actionRan = true }
            }.exceptionOrNull()

            assertFalse(actionRan)
            assertTrue(actual is IOException)
            assertEquals(failure.message, actual?.message)
        } finally {
            scope.cancel()
        }
    }
}
