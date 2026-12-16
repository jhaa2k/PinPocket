package com.jhaa2k.pinpocket

import android.app.Activity
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.ContentValues
import android.provider.MediaStore
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.*
import java.net.HttpURLConnection
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("library", Context.MODE_PRIVATE) }
    private val downloads by lazy { requireNotNull(getSystemService(DownloadManager::class.java)) }
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var input: EditText
    private var draft = ""
    private var message = ""
    private var destination = 0
    private var candidate: PinLinks.Result? = null
    private val titles = listOf("Home", "Downloads", "Library", "Settings")
    private val lightTheme get() = prefs.getBoolean("light", false)
    private val accent get() = if (lightTheme) Color.rgb(87, 60, 167) else Color.rgb(177, 157, 255)
    private val bg get() = if (lightTheme) Color.rgb(249, 246, 255) else Color.rgb(18, 17, 26)
    private val panel get() = if (lightTheme) Color.rgb(236, 230, 249) else Color.rgb(35, 33, 49)
    private val ink get() = if (lightTheme) Color.rgb(33, 26, 56) else Color.rgb(248, 246, 255)
    private val muted get() = if (lightTheme) Color.rgb(75, 63, 104) else Color.rgb(193, 185, 214)
    private var previousResume = false
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var checkingDownload = false
    private var lookingUpPin = false
    private var pinLookupVersion = 0
    private var mediaToImport: Uri? = null
    private var importingMedia = false

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (state != null) {
            draft = state.getString("draft", "")
            destination = state.getInt("destination")
            candidate = state.getString("candidate")?.let(PinLinks::parse)
            mediaToImport = state.getString("mediaToImport")?.let(Uri::parse)
            message = state.getString("message", "")
        } else {
            receive(intent)
        }
        show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("draft", if (::input.isInitialized && destination == 0) input.text.toString() else draft)
        outState.putInt("destination", destination)
        outState.putString("candidate", candidate?.uri?.toString())
        outState.putString("mediaToImport", mediaToImport?.toString())
        outState.putString("message", message)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
        show()
    }

    override fun onResume() {
        super.onResume()
        if (previousResume && destination in 1..2) show()
        previousResume = true
    }

    private fun receive(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        pinLookupVersion++
        lookingUpPin = false
        val type = intent.type.orEmpty()
        if (type.startsWith("image/") || type.startsWith("video/")) {
            @Suppress("DEPRECATION")
            val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            mediaToImport = stream?.takeIf { it.scheme == "content" }
            destination = 0
            draft = ""
            candidate = null
            message = if (mediaToImport == null) "No supported file was shared." else "Shared media ready to save."
            return
        }
        if (type != "text/plain") return
        mediaToImport = null
        draft = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(4096).orEmpty()
        destination = 0
        candidate = null
        message = if (draft.isBlank()) "No link was shared." else "Shared link ready to check."
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun background(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun text(value: String, sp: Float, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(dp(3).toFloat(), 1f)
        }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.add(child: View, top: Int = 0) {
        addView(child, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
    }

    private fun button(label: String, primary: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            minimumHeight = dp(48)
            minHeight = dp(48)
            minimumWidth = 0
            minWidth = 0
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setTextColor(if (primary) bg else ink)
            backgroundTintList = ColorStateList.valueOf(if (primary) accent else -1)
            background = this@MainActivity.background(if (primary) accent else panel, 14)
            if (!primary) backgroundTintList = null
            setOnClickListener { action() }
        }

    private fun show() {
        window.statusBarColor = bg
        window.navigationBarColor = bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (lightTheme)
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        root = column().apply {
            setBackgroundColor(bg)
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                setOnApplyWindowInsetsListener { v, insets ->
                    val system = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    val ime = insets.getInsets(WindowInsets.Type.ime())
                    v.setPadding(system.left, system.top, system.right, maxOf(system.bottom, ime.bottom))
                    insets
                }
            }
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = column().apply { setPadding(dp(20), dp(16), dp(20), dp(24)) }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.add(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
                titles.forEachIndexed { i, title ->
                    addView(button(title, i == destination) {
                        if (destination == 0 && ::input.isInitialized) draft = input.text.toString()
                        destination = i
                        show()
                    }.apply { isSelected = i == destination }, LinearLayout.LayoutParams(-2, -2, 1f).apply {
                        marginStart = dp(3)
                        marginEnd = dp(3)
                    })
                }
            })
        })
        setContentView(root)
        root.isFocusableInTouchMode = true
        root.requestFocus()
        body.add(text("PINPOCKET", 12f, accent, true))
        body.add(text(if (destination == 0) "Save what inspires you." else titles[destination], 28f, ink, true), 8)
        when (destination) {
            0 -> home()
            1 -> library(true)
            2 -> library(false)
            3 -> settings()
        }
    }

    private fun home() {
        body.add(text("Paste a link or share it here from Pinterest. Your saved items stay on this phone.", 15f, muted), 8)
        input = EditText(this).apply {
            hint = "Paste Pinterest or media link"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setTextColor(ink)
            setHintTextColor(muted)
            setText(draft)
            filters = arrayOf(android.text.InputFilter.LengthFilter(4096))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = this@MainActivity.background(panel, 14)
            minimumHeight = dp(56)
            contentDescription = "Link to check"
        }
        body.add(input, 24)
        body.add(button("Paste from clipboard") {
            val clipboard = getSystemService(ClipboardManager::class.java)
            val clip = clipboard?.primaryClip
            input.setText(if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.take(4096) else null)
        }, 8)
        body.add(button(
            when {
                lookingUpPin -> "Finding video file…"
                checkingDownload -> "Checking file…"
                else -> "Download file"
            }, true
        ) {
            draft = input.text.toString()
            val link = PinLinks.parse(draft)
            candidate = link
            val keyboard = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            keyboard?.hideSoftInputFromWindow(input.windowToken, 0)
            when (link?.kind) {
                null -> { message = "Enter a supported Pinterest Pin or direct media link."; show() }
                PinLinks.Kind.PIN -> downloadFromPin(link)
                else -> download(link)
            }
        }.apply { isEnabled = !lookingUpPin && !checkingDownload }, 8)
        body.add(text("Save media you own or have permission to download.", 13f, muted), 8)
        mediaToImport?.let { picked ->
            body.add(button(if (importingMedia) "Saving file…" else "Save shared media", true) {
                importMedia(picked)
            }.apply { isEnabled = !importingMedia }, 8)
        }
        if (message.isNotBlank()) body.add(text(message, 15f, muted).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, 16)
        candidate?.let { link ->
            val url = link.uri.toString()
            if (link.kind == PinLinks.Kind.PIN) {
                body.add(button("Open in Pinterest") { open(Uri.parse(url)) }, 8)
                body.add(button("Save Pin link") { saveLink(url) }, 8)
            }
        }
    }

    private fun downloadFromPin(pin: PinLinks.Result) {
        if (lookingUpPin || checkingDownload) return
        val request = ++pinLookupVersion
        lookingUpPin = true
        message = "Looking for a video file on this public Pin…"
        show()
        worker.execute {
            val result = PublicPinVideo.lookup(pin)
            runOnUiThread {
                if (isDestroyed || request != pinLookupVersion) return@runOnUiThread
                lookingUpPin = false
                when (result) {
                    is PublicPinVideo.Result.File -> download(result.link)
                    PublicPinVideo.Result.LoginRequired -> {
                        message = "This Pin requires a Pinterest login. No file was downloaded."
                        show()
                    }
                    PublicPinVideo.Result.NotAvailable -> {
                        message = "No direct video file is available from this Pin. Nothing was downloaded."
                        show()
                    }
                    PublicPinVideo.Result.NetworkError -> {
                        message = "Couldn't reach Pinterest. Check your connection and try again."
                        show()
                    }
                }
            }
        }
    }

    private fun importMedia(source: Uri) {
        if (importingMedia) return
        importingMedia = true
        show()
        Thread {
            val saved = runCatching {
                val mime = contentResolver.getType(source)?.lowercase()
                val ext = MediaFormats.extension(mime) ?: error("Unsupported file type")
                val name = "PinPocket-" + UUID.randomUUID().toString().take(12) + "." + ext
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PinPocket")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val target = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Failed to create file")
                try {
                    val input = contentResolver.openInputStream(source) ?: error("Cannot open source")
                    input.use { from ->
                        val output = contentResolver.openOutputStream(target) ?: error("Cannot open destination")
                        output.use { to ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val count = from.read(buffer)
                                if (count < 0) break
                                total += count
                                check(total <= 500L * 1024 * 1024) { "File exceeds size limit" }
                                to.write(buffer, 0, count)
                            }
                            check(total > 0L) { "Empty file" }
                        }
                    }
                    check(contentResolver.update(target, ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null) == 1)
                    Triple(target, name, mime)
                } catch (e: Exception) {
                    runCatching { contentResolver.delete(target, null, null) }
                    throw e
                }
            }
            runOnUiThread {
                importingMedia = false
                saved.onSuccess { (uri, name, mime) ->
                    val items = entries().put(JSONObject().put("localUri", uri.toString())
                        .put("mime", mime).put("name", name))
                    prefs.edit().putString("items", items.toString()).apply()
                    mediaToImport = null
                    destination = 1
                }.onFailure { message = "Couldn't save this file. Share a supported image, GIF, or video under 500 MB." }
                if (!isDestroyed) show()
            }
        }.start()
    }

    private fun entries(): JSONArray = runCatching { JSONArray(prefs.getString("items", "[]") ?: "[]") }.getOrElse { JSONArray() }

    private fun saveLink(url: String) {
        val items = entries()
        if ((0 until items.length()).any { items.getJSONObject(it).optString("url") == url }) {
            message = "Already in your library."
        } else {
            items.put(JSONObject().put("url", url))
            prefs.edit().putString("items", items.toString()).apply()
            message = "Pin link saved."
        }
        show()
    }

    private fun download(link: PinLinks.Result) {
        if (checkingDownload) return
        val url = link.uri.toString()
        val items = entries()
        if ((0 until items.length()).any {
                val row = items.getJSONObject(it)
                row.optString("url") == url && row.has("download") &&
                    status(row.getLong("download"))?.first in listOf(
                        DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_SUCCESSFUL,
                        DownloadManager.STATUS_PAUSED, DownloadManager.STATUS_PENDING)
            }) {
            message = "This file is already downloaded or in your queue."
            show()
            return
        }
        val extension = link.extension ?: return
        val name = "PinPocket-" + UUID.randomUUID().toString().take(12) + "." + extension
        checkingDownload = true
        message = "Checking the media file before downloading…"
        show()
        worker.execute {
            val type = checkMedia(link)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                checkingDownload = false
                if (type == null) {
                    message = "Couldn't verify the media file. It may be unavailable or the connection may have failed."
                    destination = 0
                    draft = url
                    candidate = link
                    show()
                } else enqueue(url, name, type)
            }
        }
    }

    private fun checkMedia(link: PinLinks.Result): String? = runCatching {
        val connection = link.uri.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Range", "bytes=0-0")
            MediaFormats.verifiedResponse(link.extension, connection.responseCode, connection.contentType)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun enqueue(url: String, name: String, type: String) {
        runCatching {
            downloads.enqueue(DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setMimeType(type)
                .setDescription("PinPocket media download")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name))
        }.onSuccess { id ->
            val items = entries()
            items.put(JSONObject().put("url", url).put("download", id).put("name", name))
            prefs.edit().putString("items", items.toString()).apply()
            destination = 1
        }.onFailure { message = "Couldn't start the download. Check available storage and try again." }
        show()
    }

    private fun status(id: Long): Pair<Int, String>? = runCatching {
        downloads.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return@use null
            val state = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            state to when (state) {
                DownloadManager.STATUS_SUCCESSFUL -> "Saved to Downloads"
                DownloadManager.STATUS_RUNNING -> if (total > 0) "Downloading · ${((done.toDouble() / total) * 100).toInt().coerceIn(0, 100)}%" else "Downloading"
                DownloadManager.STATUS_PENDING -> "Queued"
                DownloadManager.STATUS_PAUSED -> "Waiting for network or retry"
                else -> "Download failed"
            }
        }
    }.getOrNull()

    private fun library(downloadsOnly: Boolean) {
        val all = entries()
        val rows = (all.length() - 1 downTo 0).filter { (all.getJSONObject(it).has("download") || all.getJSONObject(it).has("localUri")) == downloadsOnly }
        body.add(text(if (downloadsOnly) "Your files and download status." else "Saved Pin links, stored on this device.", 15f, muted), 8)
        if (rows.isEmpty()) {
            body.add(text(if (downloadsOnly) "No downloads yet." else "No saved links yet.", 20f, ink, true), 28)
            body.add(button("Add a link", true) { destination = 0; show() }, 12)
            return
        }
        if (downloadsOnly) body.add(button("Refresh status") { show() }, 16)
        for (index in rows) {
            val item = all.getJSONObject(index)
            val url = item.optString("url")
            val id = item.optLong("download", -1)
            val localUri = item.optString("localUri").takeIf(String::isNotBlank)?.let(Uri::parse)
            val state = if (id >= 0) status(id) else null
            val saved = localUri != null || state?.first == DownloadManager.STATUS_SUCCESSFUL
            body.add(column().apply {
                background = this@MainActivity.background(panel, 16)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                add(text(if (downloadsOnly) item.optString("name", "Download") else url, 15f, ink, true))
                if (downloadsOnly) add(text(if (localUri != null) "Saved to Downloads" else state?.second ?: "File no longer available", 14f, muted), 6)
                if (!downloadsOnly) {
                    add(button("Open in Pinterest") { open(Uri.parse(url)) }, 8)
                } else if (saved) {
                    fun openItem(share: Boolean) {
                        if (localUri != null) openFile(localUri, item.optString("mime", "application/octet-stream"), share)
                        else file(id, share)
                    }
                    add(button("Open file") { openItem(false) }, 8)
                    add(button("Share file") { openItem(true) }, 4)
                } else if (state == null || state.first == DownloadManager.STATUS_FAILED) {
                    add(button("Retry") { PinLinks.parse(url)?.takeIf { it.kind != PinLinks.Kind.PIN }?.let { download(it) } }, 8)
                }
                add(button(if (!downloadsOnly) "Remove link" else if (saved) "Delete file" else "Remove download") {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setMessage(if (downloadsOnly) "Remove this download and its local file, if present?" else "Remove this saved link?")
                        .setNegativeButton("Keep", null)
                        .setPositiveButton("Remove") { _, _ ->
                            if (downloadsOnly) {
                                try {
                                    if (localUri != null) contentResolver.delete(localUri, null, null)
                                    else downloads.remove(id)
                                } catch (e: Exception) {
                                    Toast.makeText(this@MainActivity, "Couldn't remove this file.", Toast.LENGTH_SHORT).show()
                                    return@setPositiveButton
                                }
                            }
                            val next = entries().apply { remove(index) }
                            prefs.edit().putString("items", next.toString()).apply()
                            show()
                        }.show()
                }, 4)
            }, 12)
        }
    }

    private fun file(id: Long, share: Boolean) {
        val uri = downloads.getUriForDownloadedFile(id)
        if (uri == null) {
            Toast.makeText(this, "File is no longer available.", Toast.LENGTH_SHORT).show()
            return
        }
        val mime = downloads.getMimeTypeForDownloadedFile(id) ?: "application/octet-stream"
        openFile(uri, mime, share)
    }

    private fun openFile(uri: Uri, mime: String, share: Boolean) {
        val intent = if (share) Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            else Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
        intent.clipData = android.content.ClipData.newRawUri("PinPocket media", uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startSafely(if (share) Intent.createChooser(intent, "Share media") else intent)
    }

    private fun open(uri: Uri) = startSafely(Intent(Intent.ACTION_VIEW, uri))
    private fun startSafely(intent: Intent) {
        try { startActivity(intent) } catch (e: Exception) {
            Toast.makeText(this, "No app is available to open this.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun settings() {
        body.add(text("Appearance", 19f, ink, true), 18)
        body.add(button(if (lightTheme) "Switch to dark theme" else "Switch to light theme") {
            prefs.edit().putBoolean("light", !lightTheme).apply()
            show()
        }, 8)
        body.add(text("Privacy", 19f, ink, true), 20)
        body.add(text("No account, ads or app analytics. Pins and download history are stored on this phone. The website sees requests when you open or download a link.", 15f, muted), 8)
        body.add(text("About", 19f, ink, true), 24)
        body.add(text("PinPocket is an independent app and isn't affiliated with Pinterest. Download only media you have permission to save.", 15f, muted), 8)
    }
}
