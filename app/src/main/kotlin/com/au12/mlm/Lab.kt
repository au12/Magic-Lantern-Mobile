package com.au12.mlm

import android.content.Context
import android.content.Intent
import android.util.Base64
import android.webkit.JavascriptInterface
import com.au12.mlm.core.Film
import java.io.File
import java.io.IOException

/**
 * What the film creator's page can ask of the phone: to keep a print, to keep a film, to share a link. The page is au12/Filmback's
 * Film Lab, out of this app and without a network. Its calls come on a thread of the page's own.
 */
class Lab(private val context: Context, private val bench: Bench) {
    /** The film that the page opens with. */
    @Volatile var first: Film? = null
    private class Going(val name: String, val size: Long, val file: File) { val out = file.outputStream(); var got = 0L }
    private val going = HashMap<Int, Going>(); private var n = 0; private var prints = 0

    /** What was begun by a page that is gone. */
    @Synchronized fun forget() { going.values.forEach { it.out.close(); it.file.delete() }; going.clear(); prints = 0 }

    @JavascriptInterface fun first(): String = first?.let { first = null; String(it.bytes, Charsets.ISO_8859_1) } ?: ""

    @JavascriptInterface @Synchronized fun begin(name: String, size: Double): Int {
        val dir = File(context.cacheDir, "prints").apply { mkdirs() }; n++
        going[n] = Going(name.map { if (it.isISOControl() || it in "\\/:*?\"<>|") '-' else it }.joinToString("").trim(' ', '.').take(100).ifEmpty { "Print.jpg" }, size.toLong(), File(dir, "$n")); return n
    }
    @JavascriptInterface @Synchronized fun piece(id: Int, base64: String): Boolean {
        val g = going[id] ?: return false
        return try { val b = Base64.decode(base64, Base64.DEFAULT); g.got += b.size; if (g.got > MOST) throw IOException("too large"); g.out.write(b); true } catch (e: Exception) { going.remove(id); g.out.close(); g.file.delete(); false }
    }
    @JavascriptInterface @Synchronized fun end(id: Int): Boolean {
        val g = going.remove(id) ?: return false
        return try {
            g.out.close(); if (g.got != g.size) throw IOException("${g.got} of ${g.size} bytes")
            val sum = java.util.zip.CRC32()
            val shown = Gallery.save(context, g.name, System.currentTimeMillis(), Gallery.PRINTS, sum) { o -> sum.reset(); g.file.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); sum.update(b, 0, k) } } }
            prints++; bench.say((if (prints == 1) "Saved" else "$prints prints saved") + if (shown) ". In the gallery, album “${Gallery.PRINTS}”" else ". In the downloads, folder “${Gallery.PRINTS}”"); true
        } catch (_: IOException) { false } finally { g.file.delete() }
    }
    @JavascriptInterface fun failed(name: String, why: String) = bench.say("$name wasn't saved: $why".take(200))
    @JavascriptInterface fun film(text: String, name: String, note: String, can: String) {
        if (text.length > Film.MOST) return bench.say("This film is too long for a camera")
        bench.keepFilm(text.toByteArray(Charsets.ISO_8859_1), name, note.take(300), try { Base64.decode(can, Base64.DEFAULT).takeIf { it.size in 1..200_000 } } catch (_: IllegalArgumentException) { null } ?: ByteArray(0))
    }
    @JavascriptInterface fun share(link: String, name: String) {
        if (link.startsWith("https://au12.github.io/Filmback/")) bench.screen?.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, link), name))
    }
    private companion object { const val MOST = 200_000_000L }
}
