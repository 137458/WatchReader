package com.watchreader.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.watchreader.device.CrownInput
import com.watchreader.device.GearVibration
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class WristActivity : ComponentActivity() {
    private val crown = MutableSharedFlow<Float>(extraBufferCapacity = 64)
    private val model by lazy { ViewModelProvider(this)[ReaderViewModel::class.java] }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { model.importUris(it) }
    private val restorePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::previewRestoreUri) }
    private val backupSaver = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) lifecycleScope.launch { runCatching { contentResolver.openOutputStream(uri)?.use { model.export(it) } ?: error("无法创建备份文件") }.onFailure { model.showMessage(it.message ?: "备份失败") } }
    }
    private val vibrator by lazy {
        if (android.os.Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(VIBRATOR_SERVICE) as Vibrator
    }
    private val gear by lazy { GearVibration(vibrator, Settings.System.getInt(contentResolver, "crown_vibrator_instance", 24)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ReaderApp(
                model, crown, gear,
                onImport = { picker.launch(arrayOf("text/*", "application/epub+zip", "application/xhtml+xml", "application/x-fictionbook+xml", "application/x-mobipocket-ebook")) },
                onTransfer = {},
                onBackup = { backupSaver.launch("watchreader-backup.zip") },
                onRestore = { restorePicker.launch(arrayOf("application/zip")) }
            )
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent) }

    private fun handleIntent(intent: Intent?) {
        model.importUris(SharedImportUris.extract(intent))
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_SCROLL) return super.dispatchGenericMotionEvent(event)
        val source = event.source
        val raw = CrownInput.raw(source and InputDevice.SOURCE_ROTARY_ENCODER != 0, source and InputDevice.SOURCE_CLASS_POINTER != 0, event.getAxisValue(MotionEvent.AXIS_SCROLL), event.getAxisValue(MotionEvent.AXIS_VSCROLL))
        val pixels = CrownInput.pixels(raw, Settings.System.getFloat(contentResolver, "vertical_scroll_factor", 1f))
        if (pixels == 0) return super.dispatchGenericMotionEvent(event)
        crown.tryEmit(pixels.toFloat())
        return true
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
