package com.au12.mlm

import com.au12.mlm.core.Release
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Gets files from the internet: the newest Filmback from its page on GitHub, and a build from Magic Lantern's own page, which
 * is open in the app then. Only when somebody taps, and it says nothing about the phone, the card or the person.
 */
class Fetch(private val pause: Long = 1500, private val open: (String) -> Answer = { web(it) }) {
    /** [at]: where it came from in the end, after GitHub has sent us on. */
    class Answer(val code: Int, val size: Long, val stream: InputStream, val at: String = "")
    /** [size]: 0 if GitHub didn't say. Then there is always a [sum]. */
    class Newest(val version: String, val name: String, val size: Long, val link: String, val sum: String?)
    /** [message] is a whole sentence for the person. */
    open class Trouble(message: String, cause: Throwable? = null) : IOException(message, cause)
    private class Often : Trouble("GitHub has had too many questions from this network. Try again in an hour, or use the browser")

    fun newest(camera: String): Newest {
        val repo = "au12/Filmback-${if (camera == "5D") "5DC" else "EOSR"}"
        val text = try { page("https://api.github.com/repos/$repo/releases/latest") } catch (e: Often) { return shown(repo, camera) ?: throw e }
        try {
            val j = JSONObject(text); val all = j.getJSONArray("assets")
            for (i in 0 until all.length()) { val x = all.getJSONObject(i); val r = Release.named(x.getString("name")) ?: continue; val link = x.getString("browser_download_url")
                if (r.camera == camera && link.startsWith("https://github.com/$repo/releases/download/") && x.getLong("size") in 1..LARGEST)
                    return Newest(r.version, x.getString("name"), x.getLong("size"), link, x.optString("digest").takeIf { Regex("sha256:[0-9a-fA-F]{64}").matches(it) }?.substringAfter(':')?.lowercase()) }
        } catch (_: JSONException) { throw Trouble(STRANGE) }
        throw Trouble("The newest release on GitHub has no file for this camera. Try again later")
    }

    private fun page(link: String) = ask(link) { a -> a.stream.use { s -> val b = ByteArray(1 shl 16); val o = java.io.ByteArrayOutputStream(); while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > 2_000_000) throw Trouble(STRANGE) }; o.toString("UTF-8") } }

    /**
     * GitHub answers programs 60 times an hour for each address, and phones on a mobile network share theirs. Its page for
     * people has no such limit, and says the same: the newest version, the file, and its sum. Null if it looks different one day.
     */
    private fun shown(repo: String, camera: String): Newest? {
        val tag = ask("https://github.com/$repo/releases/latest") { a -> a.stream.close(); a.at }.substringAfter("https://github.com/$repo/releases/tag/", "")
        if (!Regex("v[0-9]+(\\.[0-9]+)*").matches(tag)) return null
        val html = page("https://github.com/$repo/releases/expanded_assets/$tag")
        for (m in Regex("href=\"(/$repo/releases/download/$tag/([^\"/]+))\"").findAll(html)) { val r = Release.named(m.groupValues[2]) ?: continue
            val sum = Regex("sha256:([0-9a-f]{64})").find(html.substring(m.range.last).substringBefore("href=")) ?: continue
            if (r.camera == camera) return Newest(r.version, m.groupValues[2], 0, "https://github.com" + m.groupValues[1], sum.groupValues[1]) }
        return null
    }

    /** Writes it to [to], and compares it with what GitHub says about it. [told]: how much is there. [stop]: somebody has changed their mind. */
    fun get(n: Newest, to: File, told: (Long, Long) -> Unit, stop: () -> Boolean) = ask(n.link, stop) { a ->
        val sum = MessageDigest.getInstance("SHA-256"); var got = 0L; val size = if (n.size > 0) n.size else a.size
        a.stream.use { s -> to.outputStream().use { o -> val b = ByteArray(1 shl 16)
            while (true) { if (stop()) throw Trouble(""); val k = s.read(b); if (k < 0) break; got += k; if (got > (if (n.size > 0) n.size else LARGEST)) break; try { o.write(b, 0, k) } catch (_: IOException) { throw Trouble("The phone has no room left for the download") }; sum.update(b, 0, k); told(got, size) } } }
        if (got < size) throw IOException("only $got of $size") // cut off without a word
        if (n.size > 0 && got != n.size || n.sum != null && n.sum != sum.digest().joinToString("") { "%02x".format(it) }) throw Trouble("The download isn't whole. Nothing was kept. Try again")
    }

    /**
     * The file behind a link on Magic Lantern's page. [agent], [cookies]: of the page that the person has open, because that
     * site only gives its files to a visitor it has seen. They go to that site alone, and not along if it sends us on.
     */
    fun file(link: String, agent: String, cookies: String?, to: File, told: (Long, Long) -> Unit, stop: () -> Boolean) {
        var at = link; var hops = 0
        while (true) {
            if (!fine(at)) throw Trouble("This file isn't on Magic Lantern's own site. Get it with the browser, if you trust it")
            val c = URL(at).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false; c.connectTimeout = 15_000; c.readTimeout = 30_000; c.setRequestProperty("User-Agent", agent); c.setRequestProperty("Accept-Encoding", "identity")
                if (cookies != null && URL(at).host == URL(link).host) c.setRequestProperty("Cookie", cookies)
                val code = c.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) { at = URL(URL(at), c.getHeaderField("Location") ?: throw Trouble(NOFILE)).toString(); if (++hops > 6) throw Trouble(NOFILE); continue }
                if (code != 200 || c.contentType.orEmpty().startsWith("text/html")) throw Trouble(NOFILE)
                val size = c.contentLengthLong; var got = 0L
                c.inputStream.use { s -> to.outputStream().use { o -> val b = ByteArray(1 shl 16)
                    while (true) { if (stop()) throw Trouble(""); val k = s.read(b); if (k < 0) break; got += k; if (got > 3 * LARGEST) throw Trouble("This file is too large to be Magic Lantern"); try { o.write(b, 0, k) } catch (_: IOException) { throw Trouble("The phone has no room left for the download") }; told(got, size) } } }
                if (size in (got + 1)..Long.MAX_VALUE) throw Trouble("The connection was lost. Try again")
                return
            } catch (e: Trouble) { throw e } catch (e: IOException) { throw Trouble("The connection was lost. Try again", e) } finally { c.disconnect() }
        }
    }

    /** A phone's connection drops now and then: [TRIES] times before anybody hears of it. */
    private fun <T> ask(link: String, stop: () -> Boolean = { false }, what: (Answer) -> T): T {
        var n = 1
        while (true) try {
            val a = open(link)
            return when (a.code) { 200 -> what(a); 403, 429 -> throw Often(); 404 -> throw Trouble("There is no release on GitHub yet"); else -> throw Trouble("GitHub doesn't answer as it should (${a.code}). Try again later") }
        } catch (e: Trouble) { throw e } catch (e: IOException) {
            android.util.Log.w("fetch", "try $n: $e ${e.cause ?: ""}")
            if (stop()) throw Trouble("")
            if (n++ >= TRIES || e is javax.net.ssl.SSLHandshakeException) throw Trouble(when (e) {
                is java.net.UnknownHostException -> "GitHub can't be reached. Is the phone on the internet?"
                is javax.net.ssl.SSLHandshakeException -> "This phone can't make a safe connection to GitHub. Is its date right? If it is, use the browser"
                is java.net.SocketTimeoutException -> "GitHub takes too long to answer. Try again"
                else -> "The connection was lost. Try again" }, e)
            Thread.sleep(pause)
        }
    }

    companion object {
        private const val STRANGE = "GitHub's answer makes no sense to this app. Use the browser instead"
        private const val NOFILE = "The page didn't give the file. Open it in the browser, download the zip there, and add it here"
        /** Magic Lantern's own site. */
        fun fine(link: String) = try { URL(link).let { it.protocol == "https" && (it.host == "magiclantern.fm" || it.host.endsWith(".magiclantern.fm")) } } catch (_: java.net.MalformedURLException) { false }
        const val TRIES = 3
        private const val LARGEST = 100_000_000L
        private fun web(link: String): Answer {
            val c = URL(link).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 20_000; c.setRequestProperty("User-Agent", "MagicLanternMobile"); c.setRequestProperty("Accept", "*/*"); c.setRequestProperty("Accept-Encoding", "identity")
            val code = c.responseCode
            if (c.url.protocol != "https") { c.disconnect(); throw IOException("not https") }
            return Answer(code, c.contentLengthLong, if (code == 200) c.inputStream else ByteArray(0).inputStream(), c.url.toString())
        }
    }
}
