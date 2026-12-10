package com.meysam.divanadmin

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import org.json.JSONObject

internal class AdPanelPreview(private val host: Activity, private val report: (String) -> Unit) {
    fun selectPage(key: String, pages: JSONObject?, draft: JSONObject, media: Pair<Uri, String>? = null) {
        val options = pages?.keys()?.asSequence()?.toList().orEmpty()
        val show: (String) -> Unit = { value ->
            draft.put("placement", key).put("page", value)
            launch(draft, media?.first)
        }
        if (options.isEmpty()) show("")
        else AlertDialog.Builder(host).setTitle("صفحهٔ پیش‌نمایش")
            .setItems(options.map { pages!!.optString(it) }.toTypedArray()) { _, index -> show(options[index]) }
            .setNegativeButton("انصراف", null).show()
    }

    fun draft(fields: Map<String, String>, stored: JSONObject?, file: Pair<Uri, String>?): JSONObject {
        val kind = if (file == null) stored?.optString("kind").orEmpty() else when (file.second.substringAfterLast('.').lowercase()) {
            "mp4", "webm" -> "video"
            "gif" -> "gif"
            "html", "htm" -> "html"
            else -> "image"
        }
        val content = JSONObject()
        if (kind.isNotBlank()) content.put("media", JSONObject().put("kind", kind).apply {
            if (file == null && stored != null) {
                put("url", stored.optString("url")).put("creative_url", stored.optString("creative"))
                put("width", stored.optInt("width")).put("height", stored.optInt("height"))
            }
        })
        return content.put("format", fields["format"] ?: "card")
            .put("title", fields["title"].orEmpty()).put("body", fields["body"].orEmpty())
            .put("target_url", fields["target_app"].orEmpty().ifBlank { fields["target_url"].orEmpty() })
            .put("cta", fields["cta_text"].orEmpty()).put("closable", "closable" in fields)
            .put("close_delay_seconds", fields["close_delay_seconds"]?.toIntOrNull() ?: 0)
            .put("style", JSONObject().put("bg", fields["style_bg"]).put("fg", fields["style_fg"]).put("accent", fields["style_accent"])
                .put("crop_x", offset(fields["crop_x"])).put("crop_y", offset(fields["crop_y"]))
                .put("corner_radius", fields["corner_radius"]?.toIntOrNull()?.coerceIn(0, 32)))
    }

    private fun offset(value: String?) = value.orEmpty().map { it.digitToIntOrNull()?.digitToChar() ?: it }
        .joinToString("").toIntOrNull()?.coerceIn(0, 100) ?: 50

    private fun launch(draft: JSONObject, media: Uri?) {
        val packages = listOf("com.meysam.divanemtiaz", "com.meysam.divanemtiaz.site",
            "com.meysam.divanemtiaz.debug", "com.meysam.divanemtiaz.site.debug")
        for (packageName in packages) {
            val intent = Intent("com.meysam.divan.PREVIEW_AD")
                .setComponent(ComponentName(packageName, "com.meysam.divanemtiaz.AdPreviewActivity"))
                .putExtra("com.meysam.divan.AD_PREVIEW", draft.toString())
            if (media != null) {
                intent.data = media
                intent.clipData = ClipData.newRawUri("پیش‌نمایش تبلیغ", media)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                host.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next distribution of the player app.
            } catch (_: SecurityException) {
                // The preview requires the same publisher signature on both apps.
            }
        }
        report("برای پیش‌نمایش، نسخهٔ به‌روز دیوان امتیاز با امضای رسمی را روی همین گوشی نصب کنید.")
    }
}
