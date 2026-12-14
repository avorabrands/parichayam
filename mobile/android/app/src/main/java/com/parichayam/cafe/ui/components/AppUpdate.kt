package com.parichayam.cafe.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.parichayam.cafe.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Where the APK and its version.json are published (Firebase Hosting). The app is shared as an APK, not via Play. */
const val APP_DOWNLOAD_PAGE = "https://parichayam-cafe-d80a2.web.app/download"
private const val VERSION_URL = "https://parichayam-cafe-d80a2.web.app/version.json"

/**
 * Checks once per launch whether a newer APK has been published and, if so, offers to download it.
 * version.json: {"versionCode": 2, "versionName": "1.0.1", "required": false, "notes": "..."}
 * When "required" is true the prompt can't be dismissed (for breaking server changes).
 */
@Composable
fun AppUpdatePrompt() {
    val context = LocalContext.current
    var update by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(Unit) {
        update = withContext(Dispatchers.IO) {
            runCatching {
                val c = URL(VERSION_URL).openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false
                try { if (c.responseCode == 200) JSONObject(c.inputStream.bufferedReader().readText()) else null } finally { c.disconnect() }
            }.getOrNull()?.takeIf { it.optInt("versionCode", 0) > BuildConfig.VERSION_CODE }
        }
    }
    val u = update ?: return
    val required = u.optBoolean("required", false)
    AlertDialog(
        onDismissRequest = { if (!required) update = null },
        title = { Text("New version available") },
        text = {
            Text(buildString {
                append("Version ${u.optString("versionName")} of Parichayam Restaurant is ready.")
                u.optString("notes").takeIf { it.isNotBlank() }?.let { append("\n\n$it") }
                append("\n\nTap Update, download the file and install it. Your account and orders stay as they are.")
            })
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APP_DOWNLOAD_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                if (!required) update = null
            }) { Text("Update") }
        },
        dismissButton = if (required) null else ({ TextButton(onClick = { update = null }) { Text("Later") } }),
    )
}
