package com.watchreader

import com.watchreader.device.CrownEventCollector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Test

class CrownEventCollectorTest {
    @Test
    fun interruptedScrollDoesNotStopLaterCrownEvents() = runBlocking {
        val events = MutableSharedFlow<Int>(extraBufferCapacity = 3)
        val received = mutableListOf<Int>()
        val thirdEventHandled = CompletableDeferred<Unit>()
        val collector = launch {
            CrownEventCollector.collect(events) { event ->
                if (event == 2) throw CancellationException("touch took over scrolling")
                received += event
                if (event == 3) thirdEventHandled.complete(Unit)
            }
        }
        events.subscriptionCount.first { it > 0 }

        events.emit(1)
        events.emit(2)
        events.emit(3)
        val continued = withTimeoutOrNull(1_000) {
            thirdEventHandled.await()
            true
        } ?: false
        collector.cancelAndJoin()

        assertEquals(true, continued)
        assertEquals(listOf(1, 3), received)
    }
}
