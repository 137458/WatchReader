package com.watchreader.app

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.watchreader.transfer.HttpTransferServer

internal class ForegroundTransferBinding(
    private val owner: LifecycleOwner,
    private val server: HttpTransferServer,
    private val onStopped: () -> Unit = {}
) {
    private val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP) {
            server.stop()
            onStopped()
        }
    }

    init {
        owner.lifecycle.addObserver(observer)
    }

    fun dispose() {
        owner.lifecycle.removeObserver(observer)
        server.stop()
    }
}
