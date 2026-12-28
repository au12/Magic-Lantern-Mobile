package com.au12.mlm

import android.content.ActivityNotFoundException
import android.content.Intent
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.au12.mlm.ui.Everything
import com.au12.mlm.ui.Room

class MainActivity : ComponentActivity(), Bench.Screen {
    private val bench by lazy { (application as App).bench }
    private val module = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) bench.moduleChosen(it, name(it)) }
    private val zip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) bench.zipChosen(it, name(it)) }
    private val note = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        bench.screen = this
        val still = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        setContent {
            val dark = isSystemInDarkTheme()
            LaunchedEffect(dark) {
                val none = android.graphics.Color.TRANSPARENT
                val bars = if (dark) SystemBarStyle.dark(none) else SystemBarStyle.light(none, none)
                enableEdgeToEdge(bars, bars)
            }
            val s by bench.ui.collectAsStateWithLifecycle()
            LaunchedEffect(s.busy != null) {
                if (s.busy != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            Room(dark, !still) { Everything(s, bench) }
        }
        if (b == null) bench.arrived(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); bench.arrived(i) }
    override fun onDestroy() { if (bench.screen === this) bench.screen = null; super.onDestroy() }

    override fun pickModule() = module.launch(arrayOf("*/*"))
    override fun pickZip() = zip.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed"))
    override fun open(i: Intent) { try { startActivity(i) } catch (_: ActivityNotFoundException) {} }
    override fun askForNotes() { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) note.launch(android.Manifest.permission.POST_NOTIFICATIONS) }

    private fun name(u: Uri) = contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"
}
