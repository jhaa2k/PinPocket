package com.jhaa2k.pinpocket

import android.app.Activity
import android.content.ClipData
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.EditorInfo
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
    private var activePreview: android.app.Dialog? = null
    private var previewVideo: VideoView? = null
    private val refresh = Handler(Looper.getMainLooper())
    private val downloadLabels = mutableMapOf<Long, Pair<Int, TextView>>()
    private val refreshDownloads = object : Runnable {
        override fun run() {
            if (destination != 1 || isDestroyed) return
            for ((id, entry) in downloadLabels) {
                val state = status(id)
                if (state?.first != entry.first && (state == null ||
                        state.first == DownloadManager.STATUS_SUCCESSFUL ||
                        state.first == DownloadManager.STATUS_FAILED)) {
                    show()
                    return
                }
                entry.second.text = state?.second ?: "File no longer available"
            }
            if (downloadLabels.isNotEmpty()) refresh.postDelayed(this, 1200)
        }
    }

    override fun onDestroy() {
        activePreview?.dismiss()
        refresh.removeCallbacksAndMessages(null)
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

    override fun onPause() {
        previewVideo?.pause()
        super.onPause()
    }

    override fun onStop() {
        refresh.removeCallbacks(refreshDownloads)
        super.onStop()
    }

    @Deprecated("Activity result callback for the platform document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode != 51) return
        val picked = data?.data?.takeIf { it.scheme == "content" } ?: return
        if (importingMedia) return
        if (destination == 0 && ::input.isInitialized) draft = input.text.toString()
        mediaToImport = picked
        importMedia(picked)
    }

    private fun pickMedia() {
        @Suppress("DEPRECATION")
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")), 51)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No file picker is available.", Toast.LENGTH_SHORT).show()
        }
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

    private fun button(
        label: String,
        primary: Boolean = false,
        icon: String? = null,
        small: Boolean = false,
        action: () -> Unit
    ) = Button(this).apply {
        val foreground = if (primary) bg else ink
        text = if (small) "" else label
        if (small) {
            contentDescription = label
            tooltipText = label
        }
        isAllCaps = false
        textSize = 14f
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        minHeight = dp(48)
        minimumWidth = dp(48)
        minWidth = dp(48)
        setPadding(dp(if (small) 12 else 14), dp(8), dp(if (small) 12 else 14), dp(8))
        setTextColor(foreground)
        backgroundTintList = null
        background = RippleDrawable(
            ColorStateList.valueOf(if (primary) 0x26000000 else 0x209B79EE),
            this@MainActivity.background(if (primary) accent else panel, 16), null
        )
        if (icon != null) {
            val image = LineIcon(icon, foreground).apply { setBounds(0, 0, dp(20), dp(20)) }
            compoundDrawablePadding = if (small) 0 else dp(8)
            setCompoundDrawablesRelative(image, null, null, null)
        }
        setOnClickListener { action() }
    }

    private fun iconAction(label: String, icon: String, action: () -> Unit) =
        button(label, icon = icon, small = true, action = action)

    private fun actions(vararg buttons: View) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(LinearLayout(this@MainActivity).apply {
            buttons.forEachIndexed { index, view ->
                addView(view, LinearLayout.LayoutParams(-2, -2).apply {
                    if (index > 0) marginStart = dp(8)
                })
            }
        })
    }

    private fun show() {
        refresh.removeCallbacks(refreshDownloads)
        downloadLabels.clear()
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
        val nav = LinearLayout(this).apply {
            background = this@MainActivity.background(panel, 22)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val icons = listOf("home", "download", "bookmark", "settings")
        titles.forEachIndexed { i, title ->
            val selected = i == destination
            val color = if (selected) accent else muted
            val tab = Button(this).apply {
                text = title
                isAllCaps = false
                isSelected = selected
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 2
                minWidth = 0
                minimumWidth = 0
                minHeight = dp(56)
                setTextColor(color)
                setPadding(dp(2), dp(6), dp(2), dp(6))
                compoundDrawablePadding = dp(4)
                setCompoundDrawablesRelative(null, LineIcon(icons[i], color).apply {
                    setBounds(0, 0, dp(20), dp(20))
                }, null, null)
                backgroundTintList = null
                background = RippleDrawable(ColorStateList.valueOf(0x309B79EE),
                    this@MainActivity.background(if (selected) bg else Color.TRANSPARENT, 17), null)
                setOnClickListener {
                    if (destination == 0 && ::input.isInitialized) draft = input.text.toString()
                    destination = i
                    show()
                }
            }
            nav.addView(tab, LinearLayout.LayoutParams(0, -1, 1f))
        }
        root.addView(nav, LinearLayout.LayoutParams(-1, -2).apply {
            marginStart = dp(12)
            marginEnd = dp(12)
            topMargin = dp(4)
            bottomMargin = dp(8)
        })
        setContentView(root)
        root.isFocusableInTouchMode = true
        root.requestFocus()
        if (destination == 0) body.add(text("PINPOCKET", 12f, accent, true))
        body.add(text(if (destination == 0) "Save what inspires you." else titles[destination], 28f, ink, true), 8)
        when (destination) {
            0 -> home()
            1 -> {
                library(true)
                if (downloadLabels.isNotEmpty()) refresh.postDelayed(refreshDownloads, 900)
            }
            2 -> library(false)
            3 -> settings()
        }
    }

    private fun home() {
        body.add(text("Paste a social link or share it to PinPocket.", 15f, muted), 6)
        val card = column().apply {
            background = this@MainActivity.background(panel, 24)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val field = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = this@MainActivity.background(bg, 16)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val busy = lookingUpPin || checkingDownload
        input = EditText(this).apply {
            hint = "Paste a link"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            setTextColor(ink)
            setHintTextColor(muted)
            setText(draft)
            filters = arrayOf(android.text.InputFilter.LengthFilter(4096))
            setPadding(dp(12), dp(10), dp(4), dp(10))
            background = null
            minimumHeight = dp(48)
            isEnabled = !busy
            setOnEditorActionListener { _, id, _ ->
                if (id == EditorInfo.IME_ACTION_GO && !busy) {
                    submitDownload()
                    true
                } else false
            }
        }
        field.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        field.addView(iconAction("Paste link", "paste") {
            val clip = getSystemService(ClipboardManager::class.java)?.primaryClip
            val value = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.take(4096)
            if (value.isNullOrBlank()) Toast.makeText(this, "No text to paste.", Toast.LENGTH_SHORT).show()
            else {
                input.setText(value)
                input.setSelection(input.length())
                candidate = null
            }
        }.apply { isEnabled = !busy })
        card.add(field)
        val submit = button(
            when {
                lookingUpPin -> "Finding video…"
                checkingDownload -> "Preparing download…"
                else -> "Download file"
            }, primary = true, icon = "download", action = ::submitDownload
        ).apply { isEnabled = !busy; alpha = if (busy) .7f else 1f }
        card.add(submit, 8)
        val socialNote = text("", 14f, muted)
        val bookmark = button("Save link", icon = "bookmark") {
            draft = input.text.toString()
            SocialLinks.parse(draft)?.let { saveLink(it.uri.toString()) }
        }
        card.add(socialNote, 8)
        card.add(bookmark, 8)
        fun updateLinkActions() {
            val value = input.text.toString()
            val social = if (!busy && PinLinks.parse(value) == null) SocialLinks.parse(value) else null
            socialNote.visibility = if (social == null) View.GONE else View.VISIBLE
            bookmark.visibility = socialNote.visibility
            if (social != null) {
                val options = social.platform.label == "YouTube" || social.platform.label == "Instagram"
                submit.text = if (options) "Download options" else "Open ${social.platform.label}"
                socialNote.text = if (options) "${social.platform.label} · Uses the official app’s download options."
                    else "Post link · Use the original app’s download option when available."
            } else if (!busy) {
                submit.text = "Download file"
            }
            val graphic = LineIcon(if (social == null) "download" else "open", bg).apply {
                setBounds(0, 0, dp(20), dp(20))
            }
            submit.setCompoundDrawablesRelative(graphic, null, null, null)
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                candidate = null
                updateLinkActions()
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        updateLinkActions()
        if (busy) card.add(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(accent)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, 4)
        body.add(card, 20)
        body.add(button(if (importingMedia) "Saving file…" else if (mediaToImport != null)
            "Save shared media" else "Import from phone", icon = "file") {
            draft = input.text.toString()
            val picked = mediaToImport
            if (picked == null) pickMedia() else importMedia(picked)
        }.apply { isEnabled = !importingMedia && !busy }, 12)
        if (message.isNotBlank()) body.add(text(message, 14f, muted).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, 14)
        candidate?.takeIf { !busy && it.kind == PinLinks.Kind.PIN }?.let { link ->
            val url = link.uri.toString()
            body.add(actions(
                button("Open Pin", icon = "open") { open(Uri.parse(url)) },
                iconAction("Save Pin link", "bookmark") { draft = input.text.toString(); saveLink(url) }
            ), 12)
        }
    }

    private fun submitDownload() {
        if (lookingUpPin || checkingDownload) return
        draft = input.text.toString()
        val link = PinLinks.parse(draft)
        candidate = link
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(input.windowToken, 0)
        when (link?.kind) {
            null -> {
                val social = SocialLinks.parse(draft)
                if (social != null) {
                    message = ""
                    val uri = Uri.parse(social.uri.toString())
                    when (social.platform.label) {
                        "YouTube" -> platformOptions(uri, true)
                        "Instagram" -> platformOptions(uri, false)
                        else -> open(uri)
                    }
                } else {
                    message = "Enter a supported social post or Pinterest media link."
                    show()
                }
            }
            PinLinks.Kind.PIN -> downloadFromPin(link)
            else -> download(link)
        }
    }

    private fun platformOptions(uri: Uri, youtube: Boolean) {
        val platform = if (youtube) "YouTube" else "Instagram"
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("$platform download options")
            .setMessage(if (youtube)
                "For your own uploads, export from YouTube Studio. For eligible offline videos, tap Download in YouTube and pick a quality there. Offline videos stay in YouTube, not in Gallery."
                else "Open the Reel and choose Share → Download if available. Import the saved video from your phone. If Download is missing, this route cannot save the post.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open $platform") { _, _ -> open(uri) }
        if (youtube) dialog.setNeutralButton("Studio") { _, _ -> open(Uri.parse("https://studio.youtube.com/")) }
        dialog.show()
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
                    is PublicPinVideo.Result.File -> download(result.link, pin.uri.toString())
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
            message = "Link saved to your library."
        }
        show()
    }

    private fun download(link: PinLinks.Result, sourcePin: String? = null) {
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
                    show()
                } else enqueue(url, name, type, sourcePin)
            }
        }
    }

    private fun checkMedia(link: PinLinks.Result): String? = MediaFormats.probe(link.extension) { ranged ->
        val connection = link.uri.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            if (ranged) connection.setRequestProperty("Range", "bytes=0-0")
            val status = connection.responseCode
            MediaFormats.Response(status, connection.contentType)
        } finally {
            connection.disconnect()
        }
    }

    private fun enqueue(url: String, name: String, type: String, sourcePin: String?) {
        runCatching {
            downloads.enqueue(DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setMimeType(type)
                .setDescription("PinPocket media download")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name))
        }.onSuccess { id ->
            val items = entries()
            items.put(JSONObject().put("url", url).put("download", id).put("name", name)
                .apply { if (sourcePin != null) put("sourcePin", sourcePin) })
            prefs.edit().putString("items", items.toString()).apply()
            message = ""
            destination = 1
        }.onFailure {
            destination = 0
            message = "Couldn't start the download. Check available storage and try again."
        }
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
        body.add(text(if (downloadsOnly) "Your files and download status." else "Saved social links, stored on this device.", 15f, muted), 8)
        if (rows.isEmpty()) {
            body.add(text(if (downloadsOnly) "No downloads yet." else "No saved links yet.", 20f, ink, true), 28)
            body.add(button("Add a link", true) { destination = 0; show() }, 12)
            return
        }
        for (index in rows) {
            val item = all.getJSONObject(index)
            val url = item.optString("url")
            val source = item.optString("sourcePin").ifBlank { url }
            val id = item.optLong("download", -1)
            val localUri = item.optString("localUri").takeIf(String::isNotBlank)?.let(Uri::parse)
            val state = if (id >= 0) status(id) else null
            val saved = localUri != null || state?.first == DownloadManager.STATUS_SUCCESSFUL
            body.add(column().apply {
                background = this@MainActivity.background(panel, 16)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                if (!downloadsOnly) add(text(SocialLinks.parse(url)?.platform?.label ?: "Pinterest", 12f, accent, true))
                add(text(if (downloadsOnly) item.optString("name", "Download") else url, 15f, ink, true))
                if (downloadsOnly) {
                    val label = text(if (localUri != null) "Saved to Downloads" else state?.second ?: "File no longer available",
                        14f, muted)
                    add(label, 6)
                    if (state != null && !saved && state.first != DownloadManager.STATUS_FAILED)
                        downloadLabels[id] = state.first to label
                }
                val rowActions = mutableListOf<View>()
                if (!downloadsOnly) {
                    rowActions += button("Open original", icon = "open") { open(Uri.parse(url)) }
                    rowActions += iconAction("Copy link", "copy") {
                        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Social link", url))
                        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this@MainActivity, "Link copied.", Toast.LENGTH_SHORT).show()
                    }
                } else if (saved) {
                    fun openItem(share: Boolean) {
                        if (localUri != null) openFile(localUri, item.optString("mime", "application/octet-stream"), share)
                        else file(id, share)
                    }
                    rowActions += button("Preview", icon = "play") {
                        val uri = localUri ?: downloads.getUriForDownloadedFile(id)
                        val type = if (localUri != null) item.optString("mime")
                            else downloads.getMimeTypeForDownloadedFile(id).orEmpty()
                        if (uri == null) Toast.makeText(this@MainActivity, "File is no longer available.", Toast.LENGTH_SHORT).show()
                        else previewFile(uri, type, item.optString("name", "Preview"))
                    }
                    rowActions += iconAction("Open file", "open") { openItem(false) }
                    rowActions += iconAction("Share file", "share") { openItem(true) }
                } else if ((state == null || state.first == DownloadManager.STATUS_FAILED) && source.isNotBlank()) {
                    rowActions += button("Retry", icon = "retry") {
                        val link = PinLinks.parse(source) ?: return@button
                        draft = source
                        candidate = link
                        destination = 0
                        if (link.kind == PinLinks.Kind.PIN) downloadFromPin(link) else download(link)
                    }
                }
                rowActions += iconAction(if (!downloadsOnly) "Remove link" else if (saved) "Delete file" else "Remove download", "trash") {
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
                            val next = entries().apply {
                                val current = (0 until length()).firstOrNull { slot ->
                                    val value = getJSONObject(slot)
                                    when {
                                        localUri != null -> value.optString("localUri") == localUri.toString()
                                        id >= 0 -> value.optLong("download", -1) == id
                                        else -> !value.has("download") && !value.has("localUri") && value.optString("url") == url
                                    }
                                }
                                if (current != null) remove(current)
                            }
                            prefs.edit().putString("items", next.toString()).apply()
                            show()
                        }.show()
                }
                add(actions(*rowActions.toTypedArray()), 10)
            }, 12)
        }
    }

    private fun previewFile(uri: Uri, mime: String, name: String) {
        if (uri.scheme != "content") return
        val dialog = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
        val layout = column().apply {
            setBackgroundColor(bg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        layout.add(button("Close preview", icon = "close") { dialog.dismiss() })
        layout.add(text(name, 18f, ink, true).apply { maxLines = 2 }, 8)
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        layout.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
        val status = text("Loading preview…", 14f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(panel)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        frame.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        layout.add(button("Open in another app", icon = "open") { openFile(uri, mime, false) }, 12)
        activePreview?.dismiss()
        activePreview = dialog
        var previewControls: MediaController? = null
        dialog.setOnDismissListener {
            previewControls?.hide()
            previewVideo?.stopPlayback()
            previewVideo = null
            activePreview = null
        }
        dialog.setContentView(layout)
        dialog.show()
        when {
            mime.startsWith("video/") -> {
                val video = VideoView(this)
                frame.addView(video, 0, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                val play = button("Play", primary = true, icon = "play") {}.apply { isEnabled = false }
                layout.add(play, 8)
                val controls = MediaController(this)
                video.setMediaController(controls)
                previewControls = controls
                previewVideo = video
                video.setOnPreparedListener {
                    status.visibility = View.GONE
                    play.isEnabled = true
                    video.seekTo(1)
                }
                play.setOnClickListener {
                    if (video.isPlaying) video.pause() else video.start()
                    controls.show()
                }
                video.setOnErrorListener { _, _, _ ->
                    play.isEnabled = false
                    status.visibility = View.VISIBLE
                    status.text = "This video can’t be previewed. Try opening it in another app."
                    true
                }
                video.setVideoURI(uri)
            }
            mime.startsWith("image/") -> {
                val image = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = name
                }
                frame.addView(image, 0, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                worker.execute {
                    val decoded = runCatching {
                        val source = android.graphics.ImageDecoder.createSource(contentResolver, uri)
                        android.graphics.ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                            val width = info.size.width
                            val height = info.size.height
                            val scale = minOf(1.0, 1440.0 / maxOf(width, height, 1))
                            decoder.setTargetSize(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()))
                        }
                    }.getOrNull()
                    runOnUiThread {
                        if (!dialog.isShowing || isDestroyed) return@runOnUiThread
                        if (decoded == null) status.text = "This image can’t be previewed. Try opening it in another app."
                        else {
                            image.setImageDrawable(decoded)
                            status.visibility = View.GONE
                        }
                    }
                }
            }
            else -> status.text = "Preview isn’t available for this file type."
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
        body.add(button(if (lightTheme) "Switch to dark theme" else "Switch to light theme", icon = "theme") {
            prefs.edit().putBoolean("light", !lightTheme).apply()
            show()
        }, 8)
        body.add(text("Privacy", 19f, ink, true), 20)
        body.add(text("No account, ads or app analytics. Saved links and download history are stored on this phone. The website sees requests when you open or download a link.", 15f, muted), 8)
        body.add(text("About", 19f, ink, true), 24)
        body.add(text("PinPocket is an independent app and isn't affiliated with Pinterest. Download only media you have permission to save.", 15f, muted), 8)
    }
}
