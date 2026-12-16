package com.jhaa2k.pinpocket

import android.app.Activity
import android.content.ClipData
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.EditorInfo
import android.app.DownloadManager
import android.content.ClipboardManager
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
    private val titles = listOf("Home", "Downloads", "Library", "Settings")
    private val lightTheme get() = prefs.getBoolean("light", false)
    private val accent get() = if (lightTheme) Color.rgb(87, 60, 167) else Color.rgb(177, 157, 255)
    private val bg get() = if (lightTheme) Color.rgb(249, 246, 255) else Color.rgb(18, 17, 26)
    private val panel get() = if (lightTheme) Color.rgb(236, 230, 249) else Color.rgb(35, 33, 49)
    private val ink get() = if (lightTheme) Color.rgb(33, 26, 56) else Color.rgb(248, 246, 255)
    private val muted get() = if (lightTheme) Color.rgb(75, 63, 104) else Color.rgb(193, 185, 214)
    private var previousResume = false
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val previewWorker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var previewFuture: java.util.concurrent.Future<*>? = null
    private var previewDebounce: Runnable? = null
    private var previewVersion = 0
    private var previewSource: PinLinks.Result? = null
    private var previewState: LinkPreview? = null
    private var renderPreview: (() -> Unit)? = null

    private sealed interface LinkPreview {
        data object Loading : LinkPreview
        data class Ready(val media: VerifiedMedia, val image: android.graphics.Bitmap? = null) : LinkPreview
        data class Unavailable(val reason: String, val retry: Boolean = false,
                               val image: android.graphics.Bitmap? = null) : LinkPreview
    }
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
        previewWorker.shutdownNow()
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (state != null) {
            draft = state.getString("draft", "")
            destination = state.getInt("destination")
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

    private fun receive(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        draft = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(4096).orEmpty()
        destination = 0
        message = if (draft.isBlank()) "No link was shared." else ""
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
        renderPreview = null
        if (destination != 0) cancelPreview()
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
        body.add(text("Paste a Pinterest link to see what’s available before saving.", 15f, muted), 6)
        val card = column().apply {
            background = this@MainActivity.background(panel, 24)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val field = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = this@MainActivity.background(bg, 16)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        input = EditText(this).apply {
            hint = "Paste a Pinterest link"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(ink)
            setHintTextColor(muted)
            setText(draft)
            filters = arrayOf(android.text.InputFilter.LengthFilter(4096))
            setPadding(dp(12), dp(10), dp(4), dp(10))
            background = null
            minimumHeight = dp(48)
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
                hideLinkKeyboard()
                true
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
                hideLinkKeyboard()
            }
        })
        card.add(field)
        val resultCard = column()
        card.add(resultCard, 10)
        body.add(card, 20)

        renderPreview = {
            resultCard.removeAllViews()
            val selected = previewSource
            val social = if (selected == null) SocialLinks.parse(draft) else null
            if (selected == null) {
                when {
                    social != null -> {
                        val url = social.uri.toString()
                        resultCard.add(text("${social.platform.label} · Link only", 14f, muted))
                        resultCard.add(actions(
                            button("Open", icon = "open") { open(Uri.parse(url)) },
                            button("Save link", icon = "bookmark") { saveLink(url) }
                        ), 8)
                    }
                    draft.isNotBlank() -> resultCard.add(text("Enter a supported Pinterest link.", 14f, muted))
                    else -> resultCard.add(text("Preview first. Nothing saves until you tap Download file.", 14f, muted))
                }
            } else {
                when (val state = previewState) {
                    LinkPreview.Loading -> {
                        resultCard.add(text("Checking Pinterest link…", 14f, muted).apply {
                            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                        })
                        resultCard.add(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                            isIndeterminate = true
                            indeterminateTintList = ColorStateList.valueOf(accent)
                        }, 4)
                    }
                    is LinkPreview.Ready -> {
                        val kind = when (state.media.file.kind) {
                            PinLinks.Kind.VIDEO -> "Video"
                            PinLinks.Kind.GIF -> "GIF"
                            else -> "Photo"
                        }
                        resultCard.add(text("PREVIEW  /  $kind", 12f, accent, true).apply {
                            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                        })
                        state.image?.let { bitmap ->
                            val image = ImageView(this).apply {
                                setImageBitmap(bitmap)
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                contentDescription = "$kind preview"
                                background = this@MainActivity.background(bg, 16)
                                clipToOutline = true
                            }
                            resultCard.addView(image, LinearLayout.LayoutParams(-1, dp(196)).apply { topMargin = dp(8) })
                        }
                        if (state.media.file.kind == PinLinks.Kind.VIDEO) {
                            resultCard.add(button("Play preview", icon = "play") {
                                hideLinkKeyboard()
                                previewFile(Uri.parse(state.media.url), state.media.mime, "Pinterest video", remote = true)
                            }, 8)
                        } else if (state.image == null) {
                            resultCard.add(text("Image preview couldn’t load. The file is still available to save.", 14f, muted), 8)
                        }
                        resultCard.add(button("Download file", primary = true, icon = "download") {
                            if ((previewState as? LinkPreview.Ready)?.media === state.media && selected == previewSource) {
                                hideLinkKeyboard()
                                download(state.media, selected.uri.toString().takeIf { selected.kind == PinLinks.Kind.PIN })
                            }
                        }, 8)
                    }
                    is LinkPreview.Unavailable -> {
                        resultCard.add(text(state.reason, 14f, muted).apply {
                            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                        })
                        state.image?.let { bitmap ->
                            val thumbnail = ImageView(this).apply {
                                setImageBitmap(bitmap)
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                contentDescription = "Pinterest thumbnail"
                                clipToOutline = true
                                background = this@MainActivity.background(bg, 16)
                            }
                            resultCard.addView(thumbnail, LinearLayout.LayoutParams(-1, dp(172)).apply {
                                topMargin = dp(8)
                            })
                        }
                        if (state.retry) resultCard.add(button("Try again", icon = "retry") {
                            cancelPreview()
                            refreshLinkPreview()
                        }, 8)
                    }
                    null -> Unit
                }
                if (selected.kind == PinLinks.Kind.PIN) {
                    val url = selected.uri.toString()
                    resultCard.add(actions(button("Open Pin", icon = "open") { open(Uri.parse(url)) },
                        iconAction("Save Pin link", "bookmark") { saveLink(url) }), 8)
                }
            }
        }

        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                draft = s?.toString().orEmpty()
                refreshLinkPreview()
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        refreshLinkPreview()
        if (message.isNotBlank()) body.add(text(message, 14f, muted).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, 14)
    }

    private fun hideLinkKeyboard() {
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(input.windowToken, 0)
    }

    private fun cancelPreview() {
        previewVersion++
        previewDebounce?.let(refresh::removeCallbacks)
        previewDebounce = null
        previewFuture?.cancel(true)
        previewFuture = null
        previewSource = null
        previewState = null
    }

    private fun refreshLinkPreview() {
        val source = PinLinks.parse(draft)
        if (source != previewSource) {
            cancelPreview()
            previewSource = source
            if (source != null) {
                previewState = LinkPreview.Loading
                val version = previewVersion
                val task = Runnable {
                    previewFuture = previewWorker.submit {
                        fun publish(state: LinkPreview) {
                            runOnUiThread {
                                if (!isDestroyed && destination == 0 && version == previewVersion) {
                                    previewState = state
                                    renderPreview?.invoke()
                                }
                            }
                        }
                        runCatching { loadLinkPreview(source, ::publish) }.onFailure {
                            publish(LinkPreview.Unavailable("Couldn’t load this preview. Check your connection and try again.", true))
                        }
                    }
                }
                previewDebounce = task
                refresh.postDelayed(task, 400)
            }
        }
        renderPreview?.invoke()
    }

    private fun loadLinkPreview(source: PinLinks.Result, publish: (LinkPreview) -> Unit) {
        val (file, poster) = if (source.kind == PinLinks.Kind.PIN) {
            when (val result = PublicPinVideo.lookup(source)) {
                is PublicPinVideo.Result.File -> result.link to result.poster
                is PublicPinVideo.Result.PosterOnly -> {
                    val reason = "Preview only. Pinterest didn’t provide a downloadable video file."
                    publish(LinkPreview.Unavailable(reason))
                    val image = runCatching { previewImage(result.poster) }.getOrNull()
                    if (image != null) publish(LinkPreview.Unavailable(reason, image = image))
                    return
                }
                PublicPinVideo.Result.LoginRequired ->
                    return publish(LinkPreview.Unavailable("Pinterest asks you to sign in for this Pin. Open Pin to view it in Pinterest."))
                PublicPinVideo.Result.DownloadsDisabled ->
                    return publish(LinkPreview.Unavailable("Downloads are turned off for this Pin."))
                PublicPinVideo.Result.AccessDenied ->
                    return publish(LinkPreview.Unavailable("Pinterest denied access to this Pin. Open Pin to check it."))
                PublicPinVideo.Result.Removed ->
                    return publish(LinkPreview.Unavailable("Pinterest says this Pin is unavailable. Check the link."))
                PublicPinVideo.Result.TemporarilyUnavailable ->
                    return publish(LinkPreview.Unavailable("Pinterest is temporarily unavailable. Try again shortly.", true))
                PublicPinVideo.Result.NotAvailable ->
                    return publish(LinkPreview.Unavailable("Pinterest didn’t provide a downloadable MP4 or WebM for this Pin."))
                PublicPinVideo.Result.NetworkError ->
                    return publish(LinkPreview.Unavailable("Couldn’t reach Pinterest. Check your connection and try again.", true))
            }
        } else source to null
        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
        val media = checkMedia(file) ?: return publish(LinkPreview.Unavailable("Couldn’t verify the media file. Try again or use a different link.", true))
        val imageSource = if (file.kind == PinLinks.Kind.VIDEO) poster else file
        // Video playback and saving must not wait for an optional poster to load.
        if (file.kind == PinLinks.Kind.VIDEO) publish(LinkPreview.Ready(media))
        val image = imageSource?.let { runCatching { previewImage(it) }.getOrNull() }
        if (file.kind != PinLinks.Kind.VIDEO || image != null) publish(LinkPreview.Ready(media, image))
    }

    private fun previewImage(link: PinLinks.Result): android.graphics.Bitmap? {
        if (link.kind != PinLinks.Kind.PHOTO && link.kind != PinLinks.Kind.GIF) return null
        val connection = link.uri.toURL().openConnection() as HttpURLConnection
        val bytes = try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            val limit = 6 * 1024 * 1024
            if (connection.responseCode != 200 ||
                !connection.contentType.orEmpty().startsWith("image/", ignoreCase = true) ||
                connection.contentLengthLong > limit) return null
            connection.inputStream.use { stream ->
                val output = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
                    val count = stream.read(chunk)
                    if (count < 0) break
                    if (output.size() + count > limit) return null
                    output.write(chunk, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
        val source = android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
        return android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val scale = minOf(1.0, 960.0 / maxOf(width, height, 1))
            decoder.setTargetSize(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()))
        }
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

    private fun download(media: VerifiedMedia, sourcePin: String?) {
        val url = media.url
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
        val extension = media.file.extension ?: return
        val name = "PinPocket-" + UUID.randomUUID().toString().take(12) + "." + extension
        // Reuse the verified preview URL and MIME. The explicit tap starts one system download.
        enqueue(url, name, media.mime, sourcePin)
    }

    private fun checkMedia(link: PinLinks.Result): VerifiedMedia? = VerifiedMedia.probe(link) { ranged ->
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
                else -> when (c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))) {
                    401, 403 -> "Download blocked by Pinterest"
                    404, 410 -> "The file is no longer available"
                    DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage"
                    DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Too many redirects"
                    else -> "Download failed"
                }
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
                        if (PinLinks.parse(source) == null) return@button
                        cancelPreview()
                        draft = source
                        message = ""
                        destination = 0
                        show()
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

    private fun previewFile(uri: Uri, mime: String, name: String, remote: Boolean = false) {
        if (remote) {
            if (PinLinks.classify(uri.toString())?.kind != PinLinks.Kind.VIDEO || !mime.startsWith("video/")) return
        } else if (uri.scheme != "content") return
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
        if (!remote) layout.add(button("Open in another app", icon = "open") { openFile(uri, mime, false) }, 12)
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
                val play = button("Play / pause", primary = true, icon = "play") {}.apply { isEnabled = false }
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
                    status.text = if (remote) "This video can’t be streamed for preview." else
                        "This video can’t be previewed. Try opening it in another app."
                    true
                }
                if (remote) video.setVideoURI(uri, mapOf("android-allow-cross-domain-redirect" to "0"))
                else video.setVideoURI(uri)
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
