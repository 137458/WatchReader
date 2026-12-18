package com.watchreader.app

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.watchreader.device.CrownInput
import com.watchreader.device.GearVibration
import com.watchreader.ui.applyWatchSystemBarStyle
import com.watchreader.ui.hideWatchSystemBars
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WristActivity : ComponentActivity() {
    internal val crown = MutableSharedFlow<Float>(extraBufferCapacity = 64)
    private val crownEvents = Channel<Float>(Channel.UNLIMITED)
    private val model by lazy { ViewModelProvider(this)[ReaderViewModel::class.java] }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { model.importUris(it) }
    private val restorePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::previewRestoreUri) }
    private val backupSaver = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) lifecycleScope.launch { runCatching { contentResolver.openOutputStream(uri)?.use { model.export(it) } ?: error("无法创建备份文件") }.onFailure { model.showMessage(it.message ?: "备份失败") } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyWatchSystemBarStyle { res ->
            (res.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        super.onCreate(savedInstanceState)
        window.hideWatchSystemBars()
        lifecycleScope.launch {
            for (pixels in crownEvents) {
                try {
                    crown.emit(pixels)
                } catch (cancelled: CancellationException) {
                    if (!currentCoroutineContext().isActive) throw cancelled
                }
            }
        }
        val gearThreshold = Settings.System.getInt(contentResolver, "crown_vibrator_instance", 24)
        setContent {
            ReaderApp(
                model, crown, gearThreshold,
                onImport = { picker.launch(arrayOf("text/*", "application/epub+zip", "application/xhtml+xml", "application/x-fictionbook+xml", "application/x-mobipocket-ebook")) },
                onBackup = { backupSaver.launch("watchreader-backup.zip") },
                onRestore = { restorePicker.launch(arrayOf("application/zip")) }
            )
        }
        handleIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.hideWatchSystemBars()
    }

    override fun onDestroy() {
        crownEvents.close()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent) }

    private fun handleIntent(intent: Intent?) {
        model.importUris(SharedImportUris.extract(intent))
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_SCROLL) return super.dispatchGenericMotionEvent(event)
        val source = event.source
        val raw = CrownInput.raw(source and InputDevice.SOURCE_ROTARY_ENCODER != 0, source and InputDevice.SOURCE_CLASS_POINTER != 0, event.getAxisValue(MotionEvent.AXIS_SCROLL), event.getAxisValue(MotionEvent.AXIS_VSCROLL))
        val systemFactor = ViewConfiguration.get(this).scaledVerticalScrollFactor
        val pixels = CrownInput.pixels(raw, systemFactor)
        if (pixels == 0) return super.dispatchGenericMotionEvent(event)
        return crownEvents.trySend(pixels.toFloat()).isSuccess || super.dispatchGenericMotionEvent(event)
    }
}

internal object SharedImportUris {
    fun extract(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val uris = linkedSetOf<Uri>()
        intent.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(uris::add)
        }
        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            uris.addAll(streamUris(intent))
        } else if (intent.action == Intent.ACTION_SEND) {
            streamUri(intent)?.let(uris::add)
        }
        intent.data?.let(uris::add)
        return uris.toList()
    }

    private fun streamUris(intent: Intent): List<Uri> =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }

    private fun streamUri(intent: Intent): Uri? =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        }
}
