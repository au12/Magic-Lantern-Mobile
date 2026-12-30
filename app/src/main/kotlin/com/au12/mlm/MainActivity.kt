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
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.au12.mlm.ui.Everything
import com.au12.mlm.ui.Room

class MainActivity : ComponentActivity(), Bench.Screen {
    private val bench by lazy { (application as App).bench }
    private val one = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) bench.arrived(listOf(it to name(it)), false) }
    private val many = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> bench.arrived(l.map { it to name(it) }, false) }
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { bench.saveTo(it) }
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
        if (b == null) came(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); came(i) }
    override fun onResume() { super.onResume(); bench.recount() }
    override fun onDestroy() { if (bench.screen === this) bench.screen = null; super.onDestroy() }

    /** A build or a module, opened or shared from a browser or a file manager. */
    private fun came(i: Intent?) {
        val u = when (i?.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return bench.arrived(i)
        // never one of the app's own files: another app could have it looked at that way
        if (u.scheme == "content" && u.authority?.substringAfterLast('@') != "$packageName.files") bench.arrived(listOf(u to name(u)), true)
    }

    override fun pickFile(many: Boolean) = if (many) this.many.launch(arrayOf("*/*")) else one.launch(arrayOf("*/*"))
    override fun makeFile(name: String) = save.launch(name)
    override fun open(i: Intent) { try { startActivity(i) } catch (_: ActivityNotFoundException) {} }
    override fun askForNotes() { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) note.launch(android.Manifest.permission.POST_NOTIFICATIONS) }

    private fun name(u: Uri) = (try { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: RuntimeException) { null } ?: u.lastPathSegment ?: "file").take(120)
}
