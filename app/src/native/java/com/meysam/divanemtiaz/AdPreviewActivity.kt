package com.meysam.divanemtiaz

import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.Html
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Only the signed management app can start this disposable preview task. */
class AdPreviewActivity : MainActivity() {
    private var temporary: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val draft = runCatching { JSONObject(intent.getStringExtra(AdPreview.EXTRA).orEmpty()) }.getOrNull()
        adPreview = AdPreview(draft ?: JSONObject(), null)
        super.onCreate(savedInstanceState)
        if (draft == null || intent.action != AdPreview.ACTION) { finish(); return }
        val media = draft.optJSONObject("media") ?: return
        val source = intent.data?.takeIf { it.scheme == "content" }
        val url = media.optString("url")
        if (source == null && url.isBlank()) return
        val kind = media.optString("kind")
        Thread {
            var file: File? = null
            val ready = runCatching {
                val limit = when (kind) {
                    "video" -> 15 * 1024 * 1024
                    "html" -> if (source == null) 2 * 1024 * 1024 else 512 * 1024
                    else -> 2 * 1024 * 1024
                }
                file = File.createTempFile("ad-preview-", if (kind == "video") ".mp4" else ".bin", cacheDir)
                if (source != null) {
                    requireNotNull(contentResolver.openInputStream(source)).use { copyMedia(it, file!!, limit) }
                } else {
                    val address = URL(url)
                    require(address.protocol == "https" && address.userInfo == null)
                    val connection = address.openConnection() as HttpURLConnection
                    try {
                        Tls.apply(connection)
                        connection.connectTimeout = 10000
                        connection.readTimeout = 15000
                        connection.instanceFollowRedirects = false
                        require(connection.responseCode == 200)
                        connection.inputStream.use { copyMedia(it, file!!, limit) }
                    } finally {
                        connection.disconnect()
                    }
                }
                if (source != null && kind == "html") {
                    @Suppress("DEPRECATION")
                    val copy = Html.fromHtml(file!!.readText()).toString().trim()
                    val blocks = JSONArray().put(JSONObject().put("text", copy.take(1500)))
                    file!!.writeText(JSONObject().put("blocks", blocks).toString())
                }
                file
            }.getOrNull()
            val size = if (ready != null && kind in setOf("image", "gif")) {
                BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                    BitmapFactory.decodeFile(ready.path, this)
                }
            } else null
            runOnUiThread {
                if (ready == null || isFinishing || isDestroyed) {
                    file?.delete()
                    if (!isFinishing && !isDestroyed) Toast.makeText(this, "پیش‌نمایش فایل آماده نشد.", Toast.LENGTH_LONG).show()
                } else {
                    temporary = ready
                    size?.let { adPreview?.setMediaDimensions(it.outWidth, it.outHeight) }
                    updateAdPreviewMedia(ready)
                }
            }
        }.start()
    }

    private fun copyMedia(input: InputStream, file: File, limit: Int) {
        file.outputStream().use { output ->
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                total += size
                require(total <= limit)
                output.write(buffer, 0, size)
            }
            require(total > 0)
        }
    }

    override fun onDestroy() {
        temporary?.delete()
        super.onDestroy()
    }
}
