package com.example.musicapp

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfo
import com.qmdeve.liquidglass.widget.LiquidGlassView
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

class MainActivity : Activity() {

    private val seedOnlineTracks = listOf(
        Track(
            title = "Play Sample",
            artist = "Google Test Media",
            album = "Online radio",
            uri = "https://storage.googleapis.com/exoplayer-test-media-0/play.mp3",
            artworkUri = null,
            durationMs = 59_000,
            source = Source.ONLINE,
            contentType = "Bài hát",
            mood = "Nạp năng lượng",
            format = "MP3"
        ),
        Track(
            title = "Jazz in Paris",
            artist = "Media Sample",
            album = "Late night playlist",
            uri = "https://storage.googleapis.com/exoplayer-test-media-0/Jazz_In_Paris.mp3",
            artworkUri = null,
            durationMs = 103_000,
            source = Source.ONLINE,
            contentType = "Playlist",
            mood = "Thư giãn",
            format = "MP3"
        )
    )
    private val youtubeTracks = mutableListOf<Track>()
    private val onlineSearchResults = mutableListOf<Track>()
    private val downloadTracks = mutableListOf<Track>()
    private val recentTracks = mutableListOf<Track>()
    private val queue = mutableListOf<Track>()
    private val favoriteUris = linkedSetOf<String>()
    private val playCounts = mutableMapOf<String, Int>()
    private val playlists = linkedMapOf<String, MutableList<String>>(
        FAVORITES_PLAYLIST to mutableListOf(),
        "Nghe gần đây" to mutableListOf(),
        "Tải xuống" to mutableListOf(),
        "Ngủ ngon" to mutableListOf(),
        "Chill" to mutableListOf()
    )

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var currentPage = Page.HOME
    private var renderedPage = Page.HOME
    private var isBackNavigating = false
    private val pageHistory = mutableListOf<Page>()
    private var currentSource = Source.ONLINE
    private var currentIndex = 0
    private var userSeeking = false
    private var playbackState = PlaybackState.IDLE
    private var errorMessage: String? = null
    private var selectedHomeChip = "Tất cả"
    private var libraryMode = "Bài hát"
    private var librarySort = "Mới nhất"
    private var libraryFilter = "Tất cả"
    private var searchQuery = ""
    private var lastOnlineSearchQuery = ""
    private var onlineSearchLoading = false
    private var onlineSearchMessage = "Nhập tên bài hoặc nghệ sĩ rồi bấm Tìm online."
    private var onlineStatusText: TextView? = null
    private var pendingSearchRunnable: Runnable? = null
    private val searchHistory = mutableListOf<String>()
    private var autoPlayNext = true
    private var notificationsEnabled = false
    private var themeMode = "Glass tối"
    private var audioQuality = "Tự động"
    private var youtubeAccountName = ""
    private var youtubeConnected = false
    private var homeOnlineLoaded = false
    private var fullPlayerOverlay: View? = null
    private lateinit var preferences: android.content.SharedPreferences
    private val youtubeApi by lazy { YouTubeMusicApi() }
    private val remoteArtworkCache = mutableMapOf<String, Bitmap>()

    private lateinit var rootFrame: FrameLayout
    private lateinit var liquidGlassSource: FrameLayout
    private lateinit var content: LinearLayout
    private lateinit var miniPlayer: LinearLayout
    private lateinit var bottomNav: LinearLayout
    private lateinit var miniArtwork: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var miniPlayButton: Button
    private lateinit var notificationManager: NotificationManager
    private lateinit var mediaSession: MediaSession
    private var mainSeekBar: SeekBar? = null
    private var mainTimeText: TextView? = null
    private var fullSeekBar: SeekBar? = null
    private var fullTimeText: TextView? = null
    private var lastBackPressAt = 0L
    private var backCallback: OnBackInvokedCallback? = null

    private val progressTick = object : Runnable {
        override fun run() {
            updateProgressViews()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = getSharedPreferences("music_glass_state", MODE_PRIVATE)
        NewPipe.init(
            GlassDownloader(),
            Localization("vi", "VN"),
            ContentCountry("VN")
        )
        restoreState()
        setupMediaNotification()
        configureWindow()
        setContentView(createContentView())
        registerBackNavigation()
        requestNotificationPermission()
        requestPermissionAndScanDownloads()
        render()
        preloadYoutubeHome()
        handler.post(progressTick)
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressTick)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        mediaSession.release()
        notificationManager.cancel(PLAYBACK_NOTIFICATION_ID)
        releasePlayer(resetUi = false)
        super.onDestroy()
    }

    @Deprecated("Use OnBackInvokedCallback on Android 13+.")
    override fun onBackPressed() {
        handleBackNavigation()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationAction(intent.action)
    }

    private fun registerBackNavigation() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || backCallback != null) return
        backCallback = OnBackInvokedCallback { handleBackNavigation() }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            backCallback!!
        )
    }

    private fun handleBackNavigation() {
        if (fullPlayerOverlay != null) {
            hideNowPlaying()
            return
        }

        if (pageHistory.isNotEmpty()) {
            isBackNavigating = true
            currentPage = pageHistory.removeAt(pageHistory.lastIndex)
            render()
            isBackNavigating = false
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPressAt < 1_600L) {
            finish()
        } else {
            lastBackPressAt = now
            Toast.makeText(this, "Nhấn Back lần nữa để thoát app.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == AUDIO_PERMISSION_REQUEST) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                scanDownloadAudio()
            } else {
                Toast.makeText(this, "Hãy cấp quyền Âm thanh để tự quét Download.", Toast.LENGTH_LONG).show()
            }
            render()
        }
    }

    @Deprecated("Used for ACTION_OPEN_DOCUMENT on older Activity APIs.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_AUDIO_REQUEST || resultCode != RESULT_OK || data == null) return

        val selectedUris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                selectedUris += clip.getItemAt(index).uri
            }
        }
        data.data?.let { selectedUris += it }
        if (selectedUris.isEmpty()) return

        val takeFlags = data.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

        selectedUris.distinct().forEachIndexed { index, uri ->
            runCatching { contentResolver.takePersistableUriPermission(uri, takeFlags) }
            downloadTracks += Track(
                title = queryDisplayName(uri) ?: "File đã chọn ${index + 1}",
                artist = "Bộ nhớ thiết bị",
                album = "Manual pick",
                uri = uri.toString(),
                artworkUri = null,
                durationMs = 0,
                source = Source.DOWNLOAD,
                contentType = "Bài hát",
                mood = "Đã tải xuống",
                format = "Local"
            )
        }

        currentPage = Page.LIBRARY
        libraryMode = "Đã tải xuống"
        currentSource = Source.DOWNLOAD
        render()
    }

    private fun createContentView(): View {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        liquidGlassSource = AuroraFrameLayout(this)
        rootFrame.addView(liquidGlassSource, fullFrameParams())

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), statusBarHeight() + dp(12), dp(20), dp(176))
            setBackgroundColor(Color.TRANSPARENT)
            clipToPadding = false
        }
        scrollView.addView(content)
        rootFrame.addView(scrollView, fullFrameParams())

        miniPlayer = createMiniPlayer()
        rootFrame.addView(miniPlayer, miniPlayerParams())

        bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = frostedGlassDrawable(dp(30))
            elevation = dp(14).toFloat()
        }
        rootFrame.addView(bottomNav, bottomNavParams())

        return rootFrame
    }

    private fun render() {
        if (currentPage != renderedPage) {
            if (!isBackNavigating && pageHistory.lastOrNull() != renderedPage) {
                pageHistory += renderedPage
            }
            renderedPage = currentPage
        }
        content.removeAllViews()
        mainSeekBar = null
        mainTimeText = null
        onlineStatusText = null

        when (currentPage) {
            Page.HOME -> renderHome()
            Page.LIBRARY -> renderLibrary()
            Page.SEARCH -> renderSearch()
            Page.SETTINGS -> renderSettings()
        }

        renderMiniPlayer()
        renderBottomNav()
    }

    private fun renderHome() {
        val greeting = greetingText()
        val tracks = filteredHomeTracks().filter { it.source == Source.ONLINE }.ifEmpty { onlineCatalog() }
        val current = currentTrack() ?: tracks.firstOrNull()
        val trendingOnline = youtubeTracks.filter { it.mood == "Trending" }.ifEmpty { onlineCatalog() }
        val chillOnline = youtubeTracks.filter { it.mood == "Chill" }.ifEmpty { trendingOnline }
        val sleepOnline = youtubeTracks.filter { it.mood == "Ngủ ngon" }.ifEmpty { trendingOnline }
        val energyOnline = youtubeTracks.filter { it.mood == "Energy" }.ifEmpty { trendingOnline }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        header.addView(text(greeting, 16f, false, 0xCCFFFFFF.toInt()))
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appName = text("Music Glass", 30f, true, Color.WHITE).apply {
            maxLines = 1
            includeFontPadding = false
        }
        titleRow.addView(appName, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(squareIconButton("🔔") { Toast.makeText(this, "Thông báo sẽ được thêm ở bước MediaSession.", Toast.LENGTH_SHORT).show() })
        titleRow.addView(squareIconButton("↺") {
            currentPage = Page.LIBRARY
            libraryMode = "Nghe gần đây"
            render()
        })
        titleRow.addView(squareIconButton("⚙") {
            currentPage = Page.SETTINGS
            render()
        })
        header.addView(titleRow)
        content.addView(header)

        content.addView(chipScroller(listOf("Tất cả", "Thư giãn", "Dễ ngủ", "Nạp năng lượng", "Yêu thích", "Đã tải xuống"), selectedHomeChip) {
            selectedHomeChip = it
            render()
        }, sectionParams())

        val banner = CanvasBannerView(this).apply {
            update(current, tracks.size, playbackState)
        }
        content.addView(banner, bannerParams())

        content.addView(sectionHeader("Trending", "Bài online nổi bật") {
            currentPage = Page.SEARCH
            searchQuery = "trending music"
            triggerOnlineSearch(force = true)
        }, sectionParams())
        content.addView(homeBannerScroller(trendingOnline.take(8)), sectionParams())

        content.addView(text("Thể loại", 20f, true, Color.WHITE), sectionParams())
        content.addView(genreBannerScroller(), tightSectionParams())

        content.addView(sectionHeader("Nghe lại", "Bài vừa phát gần đây") {
            currentPage = Page.LIBRARY
            libraryMode = "Nghe gần đây"
            render()
        }, sectionParams())
        content.addView(replayScroller(if (recentTracks.isEmpty()) tracks else recentTracks), sectionParams())

        content.addView(sectionHeader("Chọn nhanh đài phát", "Gợi ý nghe ngay") {
            queue.clear()
            queue += trendingOnline
            trendingOnline.firstOrNull()?.let { playTrack(it) }
        }, sectionParams())
        addQuickGroup("Đề xuất cho bạn", tracks)
        addQuickGroup("Đang thịnh hành", onlineCatalog().reversed())
        addQuickGroup("Nhạc thư giãn", allTracks().filter { it.mood == "Thư giãn" }.ifEmpty { tracks })
        addQuickGroup("Nhạc ngủ", allTracks().filter { it.mood == "Dễ ngủ" }.ifEmpty { downloadTracks.take(4) })
        addQuickGroup("Nhạc đã tải", downloadTracks.take(5))
    }

    private fun preloadYoutubeHome() {
        if (homeOnlineLoaded) return
        homeOnlineLoaded = true
        Thread {
            val queries = listOf(
                "Trending" to "top hits vietnam music",
                "Chill" to "chill music youtube music",
                "Ngủ ngon" to "sleep relaxing music",
                "Energy" to "workout energy music"
            )
            val moods = queries.map { it.first }.toSet()
            val loaded = queries.flatMap { (mood, query) ->
                runCatching {
                    youtubeApi.search(query).take(8).map {
                        it.copy(mood = mood, contentType = "YouTube Music")
                    }
                }.getOrElse {
                    Log.e(TAG, "Home YouTube preload failed: $query ${it.message}", it)
                    emptyList()
                }
            }
            runOnUiThread {
                youtubeTracks.removeAll { it.mood in moods }
                youtubeTracks += loaded
                if (currentPage == Page.HOME) render()
            }
        }.start()
    }

    private fun renderLibrary() {
        content.addView(pageTitle("Thư viện", "Bài hát, playlist, album, nghệ sĩ và nhạc trong máy"))
        content.addView(chipScroller(listOf("Bài hát", "Nhạc trong máy", "Playlist", "Album", "Nghệ sĩ", "Đã tải xuống", "Yêu thích", "Nghe gần đây", "Queue"), libraryMode) {
            libraryMode = it
            render()
        }, sectionParams())
        content.addView(chipScroller(listOf("Mới nhất", "Cũ nhất", "A-Z", "Nghe nhiều nhất"), librarySort) {
            librarySort = it
            render()
        }, tightSectionParams())
        content.addView(chipScroller(listOf("Tất cả", "Online", "Download", "Local file"), libraryFilter) {
            libraryFilter = it
            render()
        }, tightSectionParams())

        if (libraryMode == "Playlist") {
            renderPlaylists()
            return
        }
        if (libraryMode == "Queue") {
            renderQueue()
            return
        }
        if (libraryMode == "Nhạc trong máy") {
            renderLocalMusic()
            return
        }

        val tracks = libraryTracks()
        if (tracks.isEmpty()) {
            content.addView(emptyCard("Chưa có nội dung", "Bấm Quét Download hoặc đổi bộ lọc để xem bài hát."))
            return
        }

        if (libraryMode == "Album") {
            tracks.groupBy { it.album }.forEach { (album, songs) ->
                content.addView(libraryGroupRow(album, "${songs.size} bài", songs.firstOrNull()))
            }
            return
        }

        if (libraryMode == "Nghệ sĩ") {
            tracks.groupBy { it.artist }.forEach { (artist, songs) ->
                content.addView(libraryGroupRow(artist, "${songs.size} bài", songs.firstOrNull()))
            }
            return
        }

        tracks.forEach { track ->
            content.addView(trackRow(track, showFavorite = true), tightSectionParams())
        }
    }

    private fun renderSearch() {
        content.addView(pageTitle("Tìm kiếm", "Tìm theo tên bài, nghệ sĩ, file hoặc playlist"))

        val searchBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(10), dp(10))
            background = liquidGlassDrawable(dp(28), 0x33111117)
            elevation = dp(14).toFloat()
        }
        val input = EditText(this).apply {
            setText(searchQuery)
            hint = "Nhập tên bài hát, nghệ sĩ, file..."
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(0xAAFFFFFF.toInt())
            background = null
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, dp(8), 0)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    triggerOnlineSearch(force = true)
                    true
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty()
                    rebuildSearchResults()
                    scheduleOnlineSearch(searchQuery)
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        searchBox.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        searchBox.addView(glassActionButton("Online") {
            triggerOnlineSearch(force = true)
        }, LinearLayout.LayoutParams(dp(82), dp(44)).apply {
            marginEnd = dp(6)
        })
        searchBox.addView(iconButton("✕") {
            searchQuery = ""
            cancelPendingOnlineSearch()
            onlineSearchResults.clear()
            onlineSearchMessage = "Nhập tên bài hoặc nghệ sĩ rồi bấm Tìm online."
            input.setText("")
            onlineStatusText?.text = onlineSearchMessage
            rebuildSearchResults()
        })
        content.addView(searchBox, sectionParams())
        content.addView(glassCard(CARD_GLASS).apply {
            addView(text("Online Music", 16f, true, Color.WHITE))
            onlineStatusText = text(onlineSearchMessage, 13f, false, TEXT_MUTED).withTopMargin(2) as TextView
            addView(onlineStatusText)
        }, tightSectionParams())

        content.addView(text("Gợi ý phổ biến", 18f, true, Color.WHITE), sectionParams())
        content.addView(chipScroller(listOf("Jazz", "Chill", "Sleep", "Download", "Radio", "Energy"), "") {
            searchQuery = it
            triggerOnlineSearch(force = true)
        }, tightSectionParams())

        content.addView(text("Lịch sử tìm kiếm", 18f, true, Color.WHITE), sectionParams())
        val history = (searchHistory + recentTracks.map { it.title } + listOf("Play Sample", "Jazz", "Download")).distinct().take(8)
        content.addView(chipScroller(history, "") {
            searchQuery = it
            triggerOnlineSearch(force = true)
        }, tightSectionParams())

        searchResultsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(searchResultsContainer)
        rebuildSearchResults()
    }

    private var searchResultsContainer: LinearLayout? = null

    private fun scheduleOnlineSearch(rawQuery: String) {
        cancelPendingOnlineSearch()
        val query = rawQuery.trim()
        if (query.length < 2) {
            onlineSearchLoading = false
            onlineSearchResults.clear()
            onlineSearchMessage = "Nhập ít nhất 2 ký tự để tìm YouTube Music."
            onlineStatusText?.text = onlineSearchMessage
            rebuildSearchResults()
            return
        }
        pendingSearchRunnable = Runnable {
            if (currentPage == Page.SEARCH && searchQuery.trim() == query) {
                maybeSearchOnline(query)
                onlineStatusText?.text = onlineSearchMessage
                rebuildSearchResults()
            }
        }
        handler.postDelayed(pendingSearchRunnable!!, 700L)
    }

    private fun cancelPendingOnlineSearch() {
        pendingSearchRunnable?.let { handler.removeCallbacks(it) }
        pendingSearchRunnable = null
    }

    private fun triggerOnlineSearch(force: Boolean = false) {
        val query = searchQuery.trim()
        if (query.length < 2) {
            onlineSearchMessage = "Nhập ít nhất 2 ký tự để tìm YouTube Music."
            onlineStatusText?.text = onlineSearchMessage
            rebuildSearchResults()
            return
        }
        cancelPendingOnlineSearch()
        hideKeyboard()
        if (force) lastOnlineSearchQuery = ""
        maybeSearchOnline(query)
        if (currentPage == Page.SEARCH && searchResultsContainer == null) {
            render()
            return
        }
        onlineStatusText?.text = onlineSearchMessage
        rebuildSearchResults()
    }

    private fun hideKeyboard() {
        val view = currentFocus ?: rootFrame
        val inputManager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        inputManager.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
    }

    private fun showYoutubeLoginDialog() {
        val input = EditText(this).apply {
            hint = "Tên hoặc email YouTube"
            setText(youtubeAccountName)
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Kết nối YouTube")
            .setMessage("Bản hiện tại lưu trạng thái tài khoản để chuẩn bị cho OAuth/cookie flow. Phát online vẫn dùng YouTube Music/NewPipe.")
            .setView(input)
            .setPositiveButton("Lưu") { _, _ ->
                youtubeAccountName = input.text?.toString()?.trim().orEmpty().ifBlank { "YouTube Music" }
                youtubeConnected = true
                saveState()
                render()
            }
            .setNegativeButton("Đăng xuất") { _, _ ->
                youtubeAccountName = ""
                youtubeConnected = false
                saveState()
                render()
            }
            .setNeutralButton("Mở YouTube") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/")))
            }
            .show()
    }

    private fun maybeSearchOnline(query: String) {
        if (query.length < 2 || onlineSearchLoading || query == lastOnlineSearchQuery) return
        lastOnlineSearchQuery = query
        onlineSearchLoading = true
        onlineSearchMessage = "Đang tìm \"$query\" trên YouTube Music..."
        onlineStatusText?.text = onlineSearchMessage
        rememberSearch(query)
        Thread {
            val webTracks = runCatching { youtubeApi.search(query) }.getOrElse {
                Log.e(TAG, "YouTube Music search failed: ${it.message}", it)
                emptyList()
            }
            val tracks = webTracks.ifEmpty {
                runCatching { youtubeApi.searchWithNewPipe(query) }.getOrElse { fallbackError ->
                    Log.e(TAG, "NewPipe search failed: ${fallbackError.message}", fallbackError)
                    emptyList()
                }
            }
            runOnUiThread {
                if (searchQuery.trim() != query && currentPage == Page.SEARCH) {
                    onlineSearchLoading = false
                    lastOnlineSearchQuery = ""
                    scheduleOnlineSearch(searchQuery)
                    return@runOnUiThread
                }
                onlineSearchResults.clear()
                onlineSearchResults += tracks
                youtubeTracks.removeAll { it.mood == "YouTube Music" }
                youtubeTracks += tracks.take(20)
                onlineSearchLoading = false
                onlineSearchMessage = if (tracks.isEmpty()) {
                    "Không tìm thấy kết quả online. Thử từ khóa khác hoặc kiểm tra mạng."
                } else {
                    "Tìm thấy ${tracks.size} bài từ YouTube Music. Bấm bài để phát."
                }
                if (currentPage == Page.SEARCH) {
                    onlineStatusText?.text = onlineSearchMessage
                    rebuildSearchResults()
                } else {
                    render()
                }
            }
        }.start()
    }

    private fun rebuildSearchResults() {
        val container = searchResultsContainer ?: return
        container.removeAllViews()
        val query = searchQuery.trim()
        val results = if (query.isBlank()) {
            allTracks().take(8)
        } else {
            val localMatches = allTracks().filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true) ||
                    it.contentType.contains(query, ignoreCase = true) ||
                    it.uri.contains(query, ignoreCase = true)
            }
            (onlineSearchResults + localMatches).distinctBy { it.uri }
        }
        if (onlineSearchLoading) {
            container.addView(emptyCard("Đang cập nhật online", "Kết quả YouTube Music sẽ tự hiện ở đây."))
        }
        if (results.isEmpty()) {
            container.addView(emptyCard("Không có kết quả", "Thử tên bài, nghệ sĩ hoặc file khác."))
            return
        }
        results.forEach { track ->
            container.addView(trackRow(track, showFavorite = true), tightSectionParams())
        }
    }

    private fun renderFunctionalSettings() {
        content.addView(pageTitle("Cài đặt", "Theme, âm thanh, thông báo và thư viện"))
        content.addView(settingsRow("Dark / Light mode", themeMode) {
            themeMode = when (themeMode) {
                "Glass tối" -> "Dark"
                "Dark" -> "Light"
                "Light" -> "Glass tối"
                else -> "Glass tối"
            }
            saveState()
            render()
        }, tightSectionParams())
        content.addView(settingsRow(
            "Tài khoản YouTube",
            if (youtubeConnected) "Đã kết nối: $youtubeAccountName" else "Chưa đăng nhập"
        ) {
            showYoutubeLoginDialog()
        }, tightSectionParams())
        content.addView(settingsRow("Theme", themeMode) {
            themeMode = when (themeMode) {
                "Glass tối" -> "OLED tối"
                "OLED tối" -> "Glass sáng"
                else -> "Glass tối"
            }
            saveState()
            render()
        }, tightSectionParams())
        content.addView(settingsRow("Chất lượng âm thanh", audioQuality) {
            audioQuality = when (audioQuality) {
                "Tự động" -> "Ưu tiên cao"
                "Ưu tiên cao" -> "Tiết kiệm dữ liệu"
                else -> "Tự động"
            }
            saveState()
            render()
        }, tightSectionParams())
        content.addView(settingsRow("Tự động phát bài tiếp theo", if (autoPlayNext) "Bật" else "Tắt") {
            autoPlayNext = !autoPlayNext
            saveState()
            render()
        }, tightSectionParams())
        content.addView(settingsRow("Thông báo phát nhạc", if (notificationsEnabled) "Bật" else "Tắt") {
            notificationsEnabled = !notificationsEnabled
            saveState()
            Toast.makeText(this, "MediaSession notification sẽ được nối ở bước phát nền.", Toast.LENGTH_SHORT).show()
            render()
        }, tightSectionParams())
        content.addView(settingsRow("Xóa cache", "Xóa kết quả online và lịch sử tìm kiếm") {
            youtubeTracks.clear()
            onlineSearchResults.clear()
            searchHistory.clear()
            lastOnlineSearchQuery = ""
            saveState()
            render()
        }, tightSectionParams())
        content.addView(settingsRow("Quét lại thư viện", "Quét thư mục Download") {
            requestPermissionAndScanDownloads(force = true)
        }, tightSectionParams())
        content.addView(settingsRow("Phiên bản", "1.0 debug") {}, tightSectionParams())
        content.addView(settingsRow("Nhà phát triển", "Music Glass") {}, tightSectionParams())
    }

    private fun renderSettings() {
        renderFunctionalSettings()
        return
        content.addView(pageTitle("Cài đặt", "Theme, âm thanh, thông báo và thư viện"))
        val rows = listOf(
            "Theme" to "Sáng / Tối / Glass",
            "Màu chủ đạo" to "Teal + Rose",
            "Chất lượng âm thanh" to "Tự động",
            "Tự động phát bài tiếp theo" to "Bật",
            "Thông báo phát nhạc" to "Cần MediaSession ở bước tiếp theo",
            "Xóa cache" to "Sẵn sàng",
            "Quét lại thư viện" to "Quét thư mục Download",
            "Phiên bản" to "1.0 debug",
            "Nhà phát triển" to "Music Glass"
        )
        rows.forEach { (title, subtitle) ->
            content.addView(settingsRow(title, subtitle), tightSectionParams())
        }
    }

    private fun renderPlaylists() {
        content.addView(actionButton("+ Tạo playlist mới") {
            showCreatePlaylistDialog(null)
        }.apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            background = liquidGlassDrawable(dp(24), 0x5520222A)
        }, sectionParams())
        playlists.forEach { (name, uris) ->
            val songs = uris.mapNotNull { uri -> allTracks().firstOrNull { it.uri == uri } }
            content.addView(playlistManageRow(name, "${songs.size} bài • chạm để phát", songs.firstOrNull()) {
                songs.firstOrNull()?.let { playTrack(it) }
            }, tightSectionParams())
        }
    }

    private fun playlistManageRow(
        name: String,
        subtitle: String,
        sample: Track?,
        action: () -> Unit
    ): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(libraryGroupRow(name, subtitle, sample, action), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(actionButton("Xóa") {
                deletePlaylist(name)
            }.apply {
                textSize = 12f
                setTextColor(Color.WHITE)
                background = liquidGlassDrawable(dp(20), 0x663D1118)
            }, LinearLayout.LayoutParams(dp(72), dp(54)).apply {
                marginStart = dp(8)
            })
        }
    }

    private fun deletePlaylist(name: String) {
        if (name == FAVORITES_PLAYLIST) {
            Toast.makeText(this, "Playlist Yêu thích được giữ lại để lưu nút tim.", Toast.LENGTH_SHORT).show()
            return
        }
        playlists.remove(name)
        saveState()
        Toast.makeText(this, "Đã xóa playlist $name.", Toast.LENGTH_SHORT).show()
        render()
    }

    private fun renderQueue() {
        if (queue.isEmpty()) {
            content.addView(emptyCard("Queue trống", "Bấm phát một bài hoặc thêm bài vào phát tiếp theo."))
            return
        }
        content.addView(actionButton("Xóa hàng chờ") {
            queue.clear()
            render()
        }, sectionParams())
        queue.forEach { track ->
            content.addView(trackRow(track, showFavorite = true, showRemoveQueue = true), tightSectionParams())
        }
    }

    private fun renderLocalMusic() {
        content.addView(actionButton("Quét lại nhạc trong máy") {
            requestPermissionAndScanDownloads(force = true)
        }.apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            background = liquidGlassDrawable(dp(24), 0x5520222A)
        }, sectionParams())

        if (downloadTracks.isEmpty()) {
            content.addView(emptyCard("Chưa thấy nhạc trong máy", "Bấm Quét lại nhạc trong máy để đọc các file âm thanh trên thiết bị."))
            return
        }

        content.addView(actionButton("Xóa danh sách nhạc đã tải khỏi app") {
            deleteDownloadedMusicList()
        }.apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            background = liquidGlassDrawable(dp(24), 0x663D1118)
        }, tightSectionParams())

        downloadTracks.forEach { track ->
            content.addView(trackRow(track, showFavorite = true), tightSectionParams())
        }
    }

    private fun deleteDownloadedMusicList() {
        downloadTracks.clear()
        playlists["Tải xuống"]?.clear()
        saveState()
        Toast.makeText(this, "Đã xóa danh sách nhạc đã tải khỏi app.", Toast.LENGTH_SHORT).show()
        render()
    }

    private fun addQuickGroup(title: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        content.addView(text(title, 18f, true, Color.WHITE), sectionParams())
        tracks.take(5).forEach { track ->
            content.addView(quickRow(track), tightSectionParams())
        }
    }

    private fun replayScroller(items: List<Track>): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, dp(12), 0)
        }
        items.take(10).forEach { track ->
            row.addView(replayCard(track), LinearLayout.LayoutParams(dp(156), dp(214)).apply {
                marginEnd = dp(12)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
    }

    private fun homeBannerScroller(items: List<Track>): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, dp(12), 0)
        }
        items.forEachIndexed { index, track ->
            row.addView(homeBannerCard(track, index), LinearLayout.LayoutParams(dp(252), dp(130)).apply {
                marginEnd = dp(12)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
    }

    private fun homeBannerCard(track: Track, index: Int): LinearLayout {
        val gradients = arrayOf(
            PRIMARY_DARK to ACCENT,
            0xFF3B5BDB.toInt() to 0xFF21C4B8.toInt(),
            0xFF7A2148.toInt() to 0xFFFFA552.toInt()
        )
        val (start, end) = gradients[index % gradients.size]
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(12), dp(12))
            background = roundedGradient(start, end, dp(30), 0x77FFFFFF)
            elevation = dp(12).toFloat()
            setOnClickListener { playTrack(track) }

            val artBox = artworkBox(dp(82))
            loadArtwork(
                artBox.findViewWithTag(ARTWORK_IMAGE_TAG),
                artBox.findViewWithTag(ARTWORK_LETTER_TAG),
                track
            )
            addView(artBox)

            val labels = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            labels.addView(text("Trending", 12f, true, 0xCCFFFFFF.toInt()))
            labels.addView(text(track.title, 17f, true, Color.WHITE).withTopMargin(2))
            labels.addView(text(track.artist, 13f, false, 0xDDFFFFFF.toInt()).withTopMargin(2))
            addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun genreBannerScroller(): View {
        val genres = listOf(
            Triple("Chill", "Nhạc thư giãn", 0xFF087B85.toInt() to 0xFF21C4B8.toInt()),
            Triple("Ngủ ngon", "Dễ ngủ, nhẹ", 0xFF243B55.toInt() to 0xFF141E30.toInt()),
            Triple("Energy", "Nạp năng lượng", 0xFFFF4E7A.toInt() to 0xFFFFA552.toInt()),
            Triple("Download", "Nhạc trong máy", 0xFF3B5BDB.toInt() to 0xFF21C4B8.toInt())
        )
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, dp(12), 0)
        }
        genres.forEach { (title, subtitle, colors) ->
            row.addView(genreCard(title, subtitle, colors.first, colors.second), LinearLayout.LayoutParams(dp(168), dp(92)).apply {
                marginEnd = dp(10)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
    }

    private fun genreCard(title: String, subtitle: String, start: Int, end: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundedGradient(start, end, dp(26), 0x66FFFFFF)
            elevation = dp(8).toFloat()
            setOnClickListener {
                currentPage = Page.SEARCH
                searchQuery = when (title) {
                    "Chill" -> "chill music youtube music"
                    "Ngủ ngon" -> "sleep relaxing music"
                    "Energy" -> "workout energy music"
                    "Download" -> "downloaded music"
                    else -> "$title music"
                }
                triggerOnlineSearch(force = true)
                return@setOnClickListener
                selectedHomeChip = when (title) {
                    "Chill" -> "Thư giãn"
                    "Ngủ ngon" -> "Dễ ngủ"
                    "Energy" -> "Nạp năng lượng"
                    "Download" -> "Đã tải xuống"
                    else -> "Tất cả"
                }
                render()
            }
            addView(text(title, 17f, true, Color.WHITE))
            addView(text(subtitle, 12f, false, 0xCCFFFFFF.toInt()).withTopMargin(2))
        }
    }

    private fun replayCard(track: Track): View {
        return glassCard(CARD_GLASS).apply {
            setOnClickListener { playTrack(track) }
            val artBox = artworkBox(dp(104))
            val image = artBox.findViewWithTag<ImageView>(ARTWORK_IMAGE_TAG)
            val letter = artBox.findViewWithTag<TextView>(ARTWORK_LETTER_TAG)
            loadArtwork(image, letter, track)
            addView(artBox)
            addView(text(track.title, 14f, true, Color.WHITE).withTopMargin(8))
            addView(text(track.artist, 12f, false, TEXT_MUTED).withTopMargin(1))
            addView(pillText(track.contentType).withTopMargin(5))
        }
    }

    private fun quickRow(track: Track): View {
        return liquidGlassPanel(dp(22), LinearLayout.HORIZONTAL).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(8), dp(8))
            elevation = dp(5).toFloat()
            setOnClickListener { playTrack(track) }

            val artBox = artworkBox(dp(54))
            loadArtwork(
                artBox.findViewWithTag(ARTWORK_IMAGE_TAG),
                artBox.findViewWithTag(ARTWORK_LETTER_TAG),
                track
            )
            addView(artBox)

            val labels = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            labels.addView(text(track.title, 15f, true, Color.WHITE))
            labels.addView(text(track.artist, 13f, false, TEXT_MUTED).withTopMargin(1))
            addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rowIconButton("▶") { playTrack(track) })
        }
    }

    private fun trackRow(
        track: Track,
        showFavorite: Boolean,
        showRemoveQueue: Boolean = false
    ): View {
        val selected = currentTrack()?.uri == track.uri
        return liquidGlassPanel(dp(22), LinearLayout.HORIZONTAL, if (selected) SELECTED else CARD_GLASS).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(10), dp(10))
            elevation = if (selected) dp(8).toFloat() else dp(4).toFloat()
            setOnClickListener { playTrack(track) }

            val artBox = artworkBox(dp(58))
            loadArtwork(
                artBox.findViewWithTag(ARTWORK_IMAGE_TAG),
                artBox.findViewWithTag(ARTWORK_LETTER_TAG),
                track
            )
            addView(artBox)

            val labels = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
            }
            labels.addView(text(track.title, 16f, true, Color.WHITE))
            labels.addView(text("${track.artist} • ${track.contentType}", 13f, false, TEXT_MUTED).withTopMargin(1))
            addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            if (showFavorite) {
                addView(rowIconButton(if (favoriteUris.contains(track.uri)) "♥" else "♡") {
                    toggleFavorite(track)
                })
            }
            addView(rowIconButton("＋") { addToQueue(track) })
            if (showRemoveQueue) {
                addView(rowIconButton("✕") {
                    queue.removeAll { it.uri == track.uri }
                    render()
                })
            } else {
                addView(rowIconButton(if (selected && playbackState == PlaybackState.PLAYING) "▮▮" else "▶") { playTrack(track) })
            }
        }
    }

    private fun libraryGroupRow(
        title: String,
        subtitle: String,
        sample: Track?,
        action: (() -> Unit)? = null
    ): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = frostedGlassDrawable(dp(22))
            elevation = dp(4).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (action != null) {
                    action()
                } else {
                    sample?.let { playTrack(it) }
                }
            }
            val artBox = artworkBox(dp(56))
            if (sample != null) {
                loadArtwork(
                    artBox.findViewWithTag(ARTWORK_IMAGE_TAG),
                    artBox.findViewWithTag(ARTWORK_LETTER_TAG),
                    sample
                )
            }
            addView(artBox)
            val labels = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            labels.addView(text(title.ifBlank { "Không rõ" }, 16f, true, Color.WHITE).apply {
                maxLines = 1
            })
            labels.addView(text(subtitle, 13f, false, 0xDDE9EEF2.toInt()).apply {
                maxLines = 1
            })
            addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(text(">", 22f, true, Color.WHITE))
        }
    }

    private fun showNowPlaying(expandFromMini: Boolean = false) {
        val track = currentTrack() ?: return
        fullPlayerOverlay?.let { rootFrame.removeView(it) }
        miniPlayer.visibility = View.GONE
        bottomNav.visibility = View.GONE
        val overlay = AuroraFrameLayout(this).apply {
            setPadding(dp(20), statusBarHeight() + dp(10), dp(20), dp(24))
            setOnClickListener { }
        }

        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(34))
        }
        scroll.addView(column)
        overlay.addView(scroll, fullFrameParams())
        attachNowPlayingSwipe(scroll, overlay)

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(fullIconButton("‹") { collapseNowPlaying(animated = true) })
        val nowPlayingTitle = text("Now Playing", 18f, true, Color.WHITE).apply {
            gravity = Gravity.CENTER
        }
        top.addView(nowPlayingTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(fullIconButton("...") { showNowPlayingOptions(track) })
        column.addView(top, sectionParams())

        val artBox = nowPlayingArtworkCard(track)
        column.addView(artBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(256)).apply {
            topMargin = dp(10)
            bottomMargin = dp(14)
        })
        column.addView(text(track.title, 23f, true, Color.WHITE).withTopMargin(12))
        column.addView(text(track.artist, 15f, false, 0xCCFFFFFF.toInt()).withTopMargin(2))

        fullSeekBar = SeekBar(this)
        fullSeekBar?.setOnSeekBarChangeListener(simpleSeekListener())
        column.addView(fullSeekBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)).apply {
            topMargin = dp(18)
        })
        fullTimeText = text("0:00 / 0:00", 13f, false, 0xCCFFFFFF.toInt()).apply {
            gravity = Gravity.CENTER
        }
        column.addView(fullTimeText)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(8))
        }
        controls.addView(controlButton(if (shuffleEnabled) "Mix On" else "Mix", weight = 0.95f) {
            shuffleEnabled = !shuffleEnabled
            showNowPlaying()
        })
        controls.addView(controlButton("Prev", weight = 0.9f) { previousTrack() })
        controls.addView(controlButton(if (playbackState == PlaybackState.PLAYING) "Pause" else "Play", primary = true, weight = 1.25f) { togglePlayback() })
        controls.addView(controlButton("Next", weight = 0.9f) { nextTrack() })
        controls.addView(controlButton(if (repeatEnabled) "Loop On" else "Loop", weight = 0.95f) {
            repeatEnabled = !repeatEnabled
            showNowPlaying()
        })
        column.addView(controls)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        actions.addView(glassActionButton(if (favoriteUris.contains(track.uri)) "♥ Yêu thích" else "♡ Yêu thích") { toggleFavorite(track) }, weightedButtonParams())
        actions.addView(glassActionButton("+ Playlist") {
            showPlaylistPicker(track)
        }, weightedButtonParams())
        column.addView(actions)

        column.addView(text("Hàng chờ phát", 18f, true, Color.WHITE), sectionParams())
        suggestedQueueTracks(track).take(7).forEach { next ->
            column.addView(trackRow(next, showFavorite = false), tightSectionParams())
        }

        fullPlayerOverlay = overlay
        rootFrame.addView(overlay, fullFrameParams())
        if (expandFromMini) {
            overlay.alpha = 0.65f
            overlay.scaleX = 0.88f
            overlay.scaleY = 0.18f
            overlay.translationY = rootFrame.height * 0.74f
            overlay.pivotX = rootFrame.width / 2f
            overlay.pivotY = rootFrame.height.toFloat()
            overlay.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(260L)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
        }
        updateProgressViews()
    }

    private fun attachNowPlayingSwipe(scroll: ScrollView, overlay: View) {
        var startY = 0f
        var dragging = false
        var canDragFromHandle = false
        val threshold = dp(88).toFloat()

        scroll.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    dragging = false
                    canDragFromHandle = scroll.scrollY <= 0 && event.y <= dp(124)
                    overlay.animate().cancel()
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaY = event.rawY - startY
                    if (canDragFromHandle && scroll.scrollY <= 0 && deltaY > dp(18)) {
                        dragging = true
                        val offset = deltaY * 0.42f
                        overlay.translationY = offset
                        val progress = (offset / dp(260)).coerceIn(0f, 1f)
                        overlay.scaleX = 1f - progress * 0.08f
                        overlay.scaleY = 1f - progress * 0.08f
                        overlay.alpha = 1f - progress * 0.22f
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        if (overlay.translationY > threshold) {
                            collapseNowPlaying(animated = true)
                        } else {
                            restoreNowPlayingPosition(overlay)
                        }
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    }

    private fun restoreNowPlayingPosition(overlay: View) {
        overlay.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(170L)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()
    }

    private fun nowPlayingArtworkCard(track: Track): FrameLayout {
        return FrameLayout(this).apply {
            background = roundedGradient(0x6621C4B8, 0x66FF4E7A, dp(34), 0x88FFFFFF.toInt())
            elevation = dp(18).toFloat()
            clipToOutline = true

            val image = ImageView(this@MainActivity).apply {
                tag = ARTWORK_IMAGE_TAG
                scaleType = ImageView.ScaleType.CENTER_CROP
                visibility = View.GONE
            }
            addView(image, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

            val letter = TextView(this@MainActivity).apply {
                tag = ARTWORK_LETTER_TAG
                textSize = 76f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            addView(letter, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            loadArtwork(image, letter, track)
        }
    }

    private var repeatEnabled = false
    private var shuffleEnabled = false

    private fun hideNowPlaying() {
        fullPlayerOverlay?.let { rootFrame.removeView(it) }
        fullPlayerOverlay = null
        fullSeekBar = null
        fullTimeText = null
        bottomNav.visibility = View.VISIBLE
        render()
    }

    private fun collapseNowPlaying(animated: Boolean) {
        val overlay = fullPlayerOverlay
        if (overlay == null || !animated) {
            hideNowPlaying()
            return
        }

        miniPlayer.visibility = View.VISIBLE
        miniPlayer.alpha = 0f
        miniPlayer.translationY = dp(24).toFloat()
        bottomNav.visibility = View.VISIBLE
        renderMiniPlayer()

        overlay.pivotX = rootFrame.width / 2f
        overlay.pivotY = rootFrame.height.toFloat()
        overlay.animate()
            .alpha(0f)
            .scaleX(0.88f)
            .scaleY(0.16f)
            .translationY(rootFrame.height * 0.74f)
            .setDuration(240L)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .withEndAction {
                fullPlayerOverlay?.let { rootFrame.removeView(it) }
                fullPlayerOverlay = null
                fullSeekBar = null
                fullTimeText = null
                miniPlayer.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(160L)
                    .setInterpolator(AccelerateDecelerateInterpolator())
                    .start()
            }
            .start()
    }

    private fun renderMiniPlayer() {
        val track = currentTrack()
        val shouldShow = track != null && playbackState != PlaybackState.IDLE
        miniPlayer.visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (track == null || !shouldShow) return
        miniTitle.text = track.title
        miniArtist.text = track.artist
        miniPlayButton.text = if (playbackState == PlaybackState.PLAYING) "II" else ">"
        loadArtwork(miniArtwork, null, track)
    }

    private fun renderBottomNav() {
        bottomNav.removeAllViews()
        listOf(
            Page.HOME to "⌂\nTrang chủ",
            Page.LIBRARY to "▦\nThư viện",
            Page.SEARCH to "⌕\nTìm kiếm"
        ).forEach { (page, label) ->
            val button = actionButton(label) {
                currentPage = page
                hideNowPlayingOnly()
                render()
            }
            button.textSize = 11f
            button.setTextColor(if (currentPage == page) Color.WHITE else 0xB3FFFFFF.toInt())
            button.background = if (currentPage == page) {
                roundedGradient(0xCC285C62.toInt(), 0xCCE45686.toInt(), dp(24), 0xCCFFFFFF.toInt())
            } else {
                roundedDrawable(0x6620222A, dp(24), 0x22FFFFFF)
            }
            bottomNav.addView(button, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                marginEnd = dp(4)
            })
        }
    }

    private fun hideNowPlayingOnly() {
        fullPlayerOverlay?.let { rootFrame.removeView(it) }
        fullPlayerOverlay = null
        fullSeekBar = null
        fullTimeText = null
        bottomNav.visibility = View.VISIBLE
    }

    private fun createMiniPlayer(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(10), dp(10))
            background = frostedGlassDrawable(dp(28))
            elevation = dp(12).toFloat()
            visibility = View.GONE
            setOnClickListener { showNowPlaying(expandFromMini = true) }

            miniArtwork = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = roundedGradient(PRIMARY_DARK, ACCENT, dp(16), PRIMARY)
            }
            addView(miniArtwork, LinearLayout.LayoutParams(dp(48), dp(48)))

            val labels = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), 0, 0, 0)
            }
            miniTitle = text("", 14f, true, Color.WHITE)
            miniArtist = text("", 12f, false, 0xCCFFFFFF.toInt())
            labels.addView(miniTitle)
            labels.addView(miniArtist.withTopMargin(1))
            addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            miniPlayButton = miniControlButton(">") { togglePlayback() }
            addView(miniPlayButton, LinearLayout.LayoutParams(dp(42), dp(42)))
            addView(miniControlButton(">>") { nextTrack() }, LinearLayout.LayoutParams(dp(42), dp(42)))
        }
    }

    private fun playTrack(track: Track) {
        currentSource = track.source
        currentIndex = activeTracks().indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        if (queue.none { it.uri == track.uri }) {
            queue.clear()
            queue += buildSmartQueue(track)
        }
        startTrack(autoPlay = true)
    }

    private fun buildSmartQueue(seed: Track): List<Track> {
        val pool = allTracks()
            .filter { it.uri != seed.uri }
            .distinctBy { it.uri }
        if (pool.isEmpty()) return listOf(seed)

        val recentArtists = recentTracks.map { it.artist }.toSet()
        val scored = pool.map { candidate ->
            val score =
                (if (candidate.artist.equals(seed.artist, ignoreCase = true)) 5 else 0) +
                    (if (candidate.mood == seed.mood) 4 else 0) +
                    (if (candidate.source == Source.ONLINE) 3 else 0) +
                    (if (candidate.artist in recentArtists) 2 else 0) +
                    (playCounts[candidate.uri] ?: 0)
            candidate to score
        }
        val recommended = scored
            .sortedWith(compareByDescending<Pair<Track, Int>> { it.second }.thenBy { it.first.title })
            .map { it.first }
            .take(8)
        val randomMix = pool.shuffled().take(8)
        return (listOf(seed) + recommended + randomMix).distinctBy { it.uri }.take(16)
    }

    private fun suggestedQueueTracks(seed: Track): List<Track> {
        return (queue.ifEmpty { buildSmartQueue(seed) })
            .filter { it.uri != seed.uri }
            .ifEmpty { buildSmartQueue(seed).filter { it.uri != seed.uri } }
    }

    private fun togglePlayback() {
        Log.d(TAG, "togglePlayback state=$playbackState source=$currentSource index=$currentIndex")
        val activePlayer = player
        when {
            activePlayer == null -> startTrack(autoPlay = true)
            activePlayer.isPlaying -> {
                activePlayer.pause()
                playbackState = PlaybackState.PAUSED
                refreshPlaybackUi()
            }
            else -> {
                runCatching {
                    activePlayer.start()
                    playbackState = PlaybackState.PLAYING
                    errorMessage = null
                    refreshPlaybackUi()
                }.onFailure {
                    showPlaybackError("Không phát tiếp được bài này.")
                }
            }
        }
    }

    private fun startTrack(autoPlay: Boolean) {
        val track = currentTrack() ?: return
        Log.d(TAG, "startTrack title=${track.title} autoPlay=$autoPlay uri=${track.uri}")
        releasePlayer(resetUi = false)
        playbackState = PlaybackState.LOADING
        errorMessage = null
        refreshPlaybackUi()

        if (track.uri.startsWith(YTMUSIC_SCHEME) || track.uri.contains("youtube.com/watch") || track.uri.contains("youtu.be/")) {
            Thread {
                val streamUrl = runCatching {
                    if (track.uri.startsWith(YTMUSIC_SCHEME)) {
                        youtubeApi.resolveStreamUrl(track.uri.removePrefix(YTMUSIC_SCHEME))
                    } else {
                        youtubeApi.resolveStreamUrlFromPage(track.uri)
                    }
                }.getOrElse {
                    Log.e(TAG, "YouTube stream resolve failed: ${it.message}", it)
                    null
                }
                runOnUiThread {
                    if (currentTrack()?.uri != track.uri) return@runOnUiThread
                    if (streamUrl.isNullOrBlank()) {
                        showPlaybackError("Không lấy được stream YouTube Music cho bài này.")
                    } else {
                        startResolvedTrack(track, streamUrl, autoPlay)
                    }
                }
            }.start()
            return
        }

        startResolvedTrack(track, track.uri, autoPlay)
    }

    private fun startResolvedTrack(track: Track, dataSource: String, autoPlay: Boolean) {
        val newPlayer = MediaPlayer()
        player = newPlayer
        try {
            newPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val mediaUri = Uri.parse(dataSource)
            if (mediaUri.scheme == "http" || mediaUri.scheme == "https") {
                newPlayer.setDataSource(dataSource)
            } else {
                newPlayer.setDataSource(this, mediaUri)
            }
            newPlayer.setOnPreparedListener { preparedPlayer ->
                Log.d(TAG, "prepared duration=${preparedPlayer.duration}")
                mainSeekBar?.max = preparedPlayer.duration.coerceAtLeast(1)
                fullSeekBar?.max = preparedPlayer.duration.coerceAtLeast(1)
                if (autoPlay) {
                    preparedPlayer.start()
                    playbackState = PlaybackState.PLAYING
                    addToHistory(track)
                } else {
                    playbackState = PlaybackState.PAUSED
                }
                errorMessage = null
                refreshPlaybackUi()
            }
            newPlayer.setOnCompletionListener {
                if (repeatEnabled) {
                    startTrack(autoPlay = true)
                } else if (!autoPlayNext) {
                    playbackState = PlaybackState.PAUSED
                    refreshPlaybackUi()
                } else {
                    nextTrack()
                }
            }
            newPlayer.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                showPlaybackError("Không phát được bài này ($what/$extra).")
                true
            }
            newPlayer.prepareAsync()
        } catch (_: IOException) {
            showPlaybackError("Không mở được nguồn âm thanh.")
        } catch (_: IllegalArgumentException) {
            showPlaybackError("Nguồn âm thanh không hợp lệ.")
        } catch (_: SecurityException) {
            showPlaybackError("Chưa có quyền đọc file âm thanh.")
        }
    }

    private fun nextTrack() {
        val tracks = if (queue.isNotEmpty()) queue else activeTracks()
        if (tracks.isEmpty()) return
        val currentUri = currentTrack()?.uri
        val currentQueueIndex = tracks.indexOfFirst { it.uri == currentUri }
        val next = if (shuffleEnabled) {
            tracks.random()
        } else {
            tracks.getOrNull(currentQueueIndex + 1) ?: tracks.first()
        }
        playTrack(next)
    }

    private fun previousTrack() {
        val tracks = if (queue.isNotEmpty()) queue else activeTracks()
        if (tracks.isEmpty()) return
        val currentUri = currentTrack()?.uri
        val currentQueueIndex = tracks.indexOfFirst { it.uri == currentUri }
        val previous = tracks.getOrNull(currentQueueIndex - 1) ?: tracks.last()
        playTrack(previous)
    }

    private fun addToHistory(track: Track) {
        recentTracks.removeAll { it.uri == track.uri }
        recentTracks.add(0, track)
        while (recentTracks.size > 30) {
            recentTracks.removeLast()
        }
        playlists["Nghe gần đây"]?.let { list ->
            list.remove(track.uri)
            list.add(0, track.uri)
        }
        playCounts[track.uri] = (playCounts[track.uri] ?: 0) + 1
        saveState()
    }

    private fun rememberSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        searchHistory.removeAll { it.equals(clean, ignoreCase = true) }
        searchHistory.add(0, clean)
        while (searchHistory.size > 12) searchHistory.removeLast()
        saveState()
    }

    private fun restoreState() {
        favoriteUris.clear()
        favoriteUris.addAll(preferences.getStringSet(KEY_FAVORITES, emptySet()).orEmpty())
        searchHistory.clear()
        preferences.getString(KEY_SEARCH_HISTORY, "")
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?.let { searchHistory.addAll(it) }
        autoPlayNext = preferences.getBoolean(KEY_AUTOPLAY, true)
        notificationsEnabled = preferences.getBoolean(KEY_NOTIFICATIONS, false)
        themeMode = preferences.getString(KEY_THEME, themeMode) ?: themeMode
        audioQuality = preferences.getString(KEY_QUALITY, audioQuality) ?: audioQuality
        youtubeAccountName = preferences.getString(KEY_YOUTUBE_ACCOUNT, "") ?: ""
        youtubeConnected = preferences.getBoolean(KEY_YOUTUBE_CONNECTED, false)
        restorePlaylistState()
        playlists[FAVORITES_PLAYLIST]?.apply {
            clear()
            addAll(favoriteUris)
        }
    }
    private fun saveState() {
        preferences.edit()
            .putStringSet(KEY_FAVORITES, favoriteUris)
            .putString(KEY_SEARCH_HISTORY, searchHistory.joinToString("\n"))
            .putBoolean(KEY_AUTOPLAY, autoPlayNext)
            .putBoolean(KEY_NOTIFICATIONS, notificationsEnabled)
            .putString(KEY_THEME, themeMode)
            .putString(KEY_QUALITY, audioQuality)
            .putString(KEY_YOUTUBE_ACCOUNT, youtubeAccountName)
            .putBoolean(KEY_YOUTUBE_CONNECTED, youtubeConnected)
            .putString(KEY_PLAYLISTS, playlistStateJson())
            .apply()
    }

    private fun restorePlaylistState() {
        val raw = preferences.getString(KEY_PLAYLISTS, null) ?: return
        runCatching {
            val json = JSONObject(raw)
            json.keys().forEach { name ->
                val items = json.optJSONArray(name) ?: JSONArray()
                val list = playlists.getOrPut(name) { mutableListOf() }
                list.clear()
                for (index in 0 until items.length()) {
                    items.optString(index).takeIf { it.isNotBlank() }?.let { list += it }
                }
            }
        }.onFailure {
            Log.e(TAG, "Failed to restore playlists: ${it.message}", it)
        }
    }

    private fun playlistStateJson(): String {
        val json = JSONObject()
        playlists.forEach { (name, uris) ->
            json.put(name, JSONArray().apply {
                uris.distinct().forEach { put(it) }
            })
        }
        return json.toString()
    }

    private fun toggleFavorite(track: Track) {
        if (favoriteUris.contains(track.uri)) {
            favoriteUris.remove(track.uri)
            playlists[FAVORITES_PLAYLIST]?.remove(track.uri)
        } else {
            favoriteUris.add(track.uri)
            playlists.getOrPut(FAVORITES_PLAYLIST) { mutableListOf() }.apply {
                if (!contains(track.uri)) add(track.uri)
            }
        }
        saveState()
        if (fullPlayerOverlay != null) {
            showNowPlaying()
        } else {
            render()
        }
    }

    private fun addToQueue(track: Track) {
        if (queue.none { it.uri == track.uri }) {
            queue += track
        }
        Toast.makeText(this, "Đã thêm vào hàng chờ", Toast.LENGTH_SHORT).show()
        renderMiniPlayer()
    }

    private fun addToDefaultPlaylist(track: Track) {
        playlists["Chill"]?.let {
            if (!it.contains(track.uri)) it += track.uri
        }
    }

    private fun showPlaylistPicker(track: Track) {
        val playlistNames = playlists.keys.toMutableList()
        val createLabel = "+ Tạo playlist mới"
        val items = (playlistNames + createLabel).toTypedArray()

        showGlassOptionsDialog("Thêm vào playlist", items) { which ->
            if (which == playlistNames.size) {
                    showCreatePlaylistDialog(track)
            } else {
                addTrackToPlaylist(track, playlistNames[which])
            }
        }
    }

    private fun showCreatePlaylistDialog(track: Track?) {
        val input = EditText(this).apply {
            hint = "Tên playlist"
            setSingleLine(true)
            setText("Playlist mới ${playlists.size + 1}")
            selectAll()
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Tạo playlist mới")
            .setView(input)
            .setPositiveButton("Tạo") { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                if (name.isBlank()) {
                    Toast.makeText(this, "Tên playlist không được để trống.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                playlists.getOrPut(name) { mutableListOf() }
                if (track != null) {
                    addTrackToPlaylist(track, name)
                } else {
                    saveState()
                    Toast.makeText(this, "Đã tạo playlist $name.", Toast.LENGTH_SHORT).show()
                    render()
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
        styleDialogWindow(dialog)
    }

    private fun addTrackToPlaylist(track: Track, playlistName: String) {
        val list = playlists.getOrPut(playlistName) { mutableListOf() }
        if (list.contains(track.uri)) {
            Toast.makeText(this, "Bài này đã có trong $playlistName.", Toast.LENGTH_SHORT).show()
        } else {
            list += track.uri
            Toast.makeText(this, "Đã thêm vào $playlistName.", Toast.LENGTH_SHORT).show()
        }
        if (playlistName == FAVORITES_PLAYLIST) {
            favoriteUris.add(track.uri)
        }
        saveState()
        if (currentPage == Page.LIBRARY && libraryMode == "Playlist") render()
    }

    private fun showNowPlayingOptions(track: Track) {
        val items = arrayOf(
            "Thay đổi chất lượng nhạc",
            "Thêm vào hàng đợi",
            "Tải bài hát",
            "Đổi màu giao diện",
            "Thêm vào playlist",
            if (favoriteUris.contains(track.uri)) "Bỏ yêu thích" else "Thêm vào yêu thích"
        )

        showGlassOptionsDialog(track.title, items) { which ->
            when (which) {
                0 -> showQualityPicker()
                1 -> addToQueue(track)
                2 -> Toast.makeText(this, "Tải bài hát sẽ được thêm ở bản tiếp theo.", Toast.LENGTH_SHORT).show()
                3 -> cycleThemeMode()
                4 -> showPlaylistPicker(track)
                5 -> toggleFavorite(track)
            }
        }
    }

    private fun showQualityPicker() {
        val qualities = arrayOf("Tự động", "Ưu tiên cao", "Tiết kiệm dữ liệu")
        showGlassOptionsDialog("Chất lượng nhạc", qualities) { which ->
                audioQuality = qualities[which]
                saveState()
                Toast.makeText(this, "Chất lượng: $audioQuality", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showGlassOptionsDialog(title: String, items: Array<String>, onItem: (Int) -> Unit) {
        lateinit var dialog: AlertDialog
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(12))
            background = dialogGlassDrawable(dp(28))
        }
        panel.addView(text(title, 20f, true, Color.WHITE).apply {
            maxLines = 2
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        items.forEachIndexed { index, item ->
            val row = TextView(this).apply {
                text = item
                textSize = 18f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                includeFontPadding = false
                setPadding(dp(14), 0, dp(14), 0)
                background = liquidGlassDrawable(dp(18), 0x4420222A)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    onItem(index)
                }
            }
            panel.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)).apply {
                topMargin = dp(8)
            })
        }

        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(panel)
        }

        dialog = AlertDialog.Builder(this)
            .setView(scroll)
            .create()
        dialog.setOnShowListener { styleDialogWindow(dialog) }
        dialog.show()
    }

    private fun styleDialogWindow(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setDimAmount(0.58f)
    }

    private fun cycleThemeMode() {
        themeMode = when (themeMode) {
            "Glass tối" -> "OLED tối"
            "OLED tối" -> "Glass sáng"
            else -> "Glass tối"
        }
        saveState()
        liquidGlassSource.invalidate()
        fullPlayerOverlay?.invalidate()
        Toast.makeText(this, "Giao diện: $themeMode", Toast.LENGTH_SHORT).show()
    }

    private fun refreshPlaybackUi() {
        updatePlaybackNotification()
        renderMiniPlayer()
        updateProgressViews()
        if (fullPlayerOverlay != null) {
            fullPlayerOverlay?.let { rootFrame.removeView(it) }
            fullPlayerOverlay = null
            showNowPlaying()
        } else {
            render()
        }
    }

    private fun updateProgressViews() {
        val activePlayer = player ?: return
        if (userSeeking || playbackState == PlaybackState.LOADING) return
        runCatching {
            val duration = activePlayer.duration.coerceAtLeast(1)
            val position = activePlayer.currentPosition.coerceIn(0, duration)
            mainSeekBar?.max = duration
            mainSeekBar?.progress = position
            fullSeekBar?.max = duration
            fullSeekBar?.progress = position
            val value = "${formatTime(position)} / ${formatTime(duration)}"
            mainTimeText?.text = value
            fullTimeText?.text = value
        }
    }

    private fun showPlaybackError(message: String) {
        releasePlayer(resetUi = false)
        playbackState = PlaybackState.ERROR
        errorMessage = message
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        render()
    }

    private fun releasePlayer(resetUi: Boolean) {
        player?.release()
        player = null
        if (resetUi) {
            playbackState = PlaybackState.IDLE
            errorMessage = null
            mainSeekBar?.progress = 0
            fullSeekBar?.progress = 0
            mainTimeText?.text = "0:00 / 0:00"
            fullTimeText?.text = "0:00 / 0:00"
            notificationManager.cancel(PLAYBACK_NOTIFICATION_ID)
        }
    }

    private fun setupMediaNotification() {
        notificationManager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                "Music Glass player",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Điều khiển phát nhạc Music Glass"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
        mediaSession = MediaSession(this, "MusicGlassSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = togglePlayback()
                override fun onPause() = togglePlayback()
                override fun onSkipToNext() = nextTrack()
                override fun onSkipToPrevious() = previousTrack()
            })
            isActive = true
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATION_PERMISSION_REQUEST)
        }
    }

    private fun handleNotificationAction(action: String?) {
        when (action) {
            ACTION_PLAY_PAUSE -> togglePlayback()
            ACTION_NEXT -> nextTrack()
            ACTION_PREVIOUS -> previousTrack()
            ACTION_FAVORITE -> currentTrack()?.let { toggleFavorite(it) }
        }
    }

    private fun updatePlaybackNotification() {
        val track = currentTrack()
        if (track == null || playbackState == PlaybackState.IDLE || playbackState == PlaybackState.ERROR) {
            notificationManager.cancel(PLAYBACK_NOTIFICATION_ID)
            return
        }

        val isPlaying = playbackState == PlaybackState.PLAYING
        val state = if (isPlaying) {
            android.media.session.PlaybackState.STATE_PLAYING
        } else {
            android.media.session.PlaybackState.STATE_PAUSED
        }
        mediaSession.setPlaybackState(
            android.media.session.PlaybackState.Builder()
                .setActions(
                    android.media.session.PlaybackState.ACTION_PLAY or
                        android.media.session.PlaybackState.ACTION_PAUSE or
                        android.media.session.PlaybackState.ACTION_PLAY_PAUSE or
                        android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT or
                        android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(state, player?.currentPosition?.toLong() ?: 0L, 1f)
                .build()
        )
        mediaSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, notificationArtwork(track))
                .build()
        )

        val notification = Notification.Builder(this, PLAYBACK_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_music_glass)
            .setContentTitle(track.title)
            .setContentText(track.artist)
            .setLargeIcon(notificationArtwork(track))
            .setContentIntent(activityIntent(null))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .addAction(Notification.Action(android.R.drawable.ic_media_previous, "Prev", activityIntent(ACTION_PREVIOUS)))
            .addAction(Notification.Action(if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (isPlaying) "Pause" else "Play", activityIntent(ACTION_PLAY_PAUSE)))
            .addAction(Notification.Action(android.R.drawable.ic_media_next, "Next", activityIntent(ACTION_NEXT)))
            .addAction(Notification.Action(android.R.drawable.btn_star_big_off, "Like", activityIntent(ACTION_FAVORITE)))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
        notificationManager.notify(PLAYBACK_NOTIFICATION_ID, notification)
    }

    private fun activityIntent(action: String?): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            if (action != null) this.action = action
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            action?.hashCode() ?: 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificationArtwork(track: Track): Bitmap {
        track.artworkUri?.let { artwork ->
            remoteArtworkCache[artwork]?.let { return it }
        }
        val size = dp(96).coerceAtLeast(96)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), PRIMARY_DARK, ACCENT, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = size * 0.48f
        canvas.drawText(track.title.firstOrNull()?.uppercaseChar()?.toString() ?: "M", size / 2f, size * 0.66f, paint)
        return bitmap
    }

    private fun requestPermissionAndScanDownloads(force: Boolean = false) {
        val permission = requiredAudioPermission()
        if (permission == null || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            scanDownloadAudio()
            return
        }
        if (force || Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(arrayOf(permission), AUDIO_PERMISSION_REQUEST)
        }
    }

    private fun requiredAudioPermission(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    private fun scanDownloadAudio() {
        val scanned = mutableListOf<Track>()
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.MIME_TYPE
        )
        val selection: String
        val selectionArgs: Array<String>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection += MediaStore.Audio.Media.RELATIVE_PATH
            selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            selectionArgs = arrayOf("%Download%")
        } else {
            @Suppress("DEPRECATION")
            projection += MediaStore.Audio.Media.DATA
            @Suppress("DEPRECATION")
            selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DATA} LIKE ?"
            selectionArgs = arrayOf("%/Download/%")
        }

        contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection.toTypedArray(),
            selection,
            selectionArgs,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val albumId = cursor.getLong(albumIdColumn)
                val mime = cursor.getString(mimeColumn).orEmpty()
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                val artworkUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                } else {
                    null
                }
                scanned += Track(
                    title = cursor.getString(titleColumn)?.ifBlank { "Không tên" } ?: "Không tên",
                    artist = cursor.getString(artistColumn)?.ifBlank { "<unknown>" } ?: "<unknown>",
                    album = cursor.getString(albumColumn)?.ifBlank { "Download" } ?: "Download",
                    uri = uri.toString(),
                    artworkUri = artworkUri,
                    durationMs = cursor.getLong(durationColumn),
                    source = Source.DOWNLOAD,
                    contentType = "Bài hát",
                    mood = "Đã tải xuống",
                    format = formatFromMime(mime)
                )
            }
        }

        downloadTracks.clear()
        downloadTracks += scanned
        playlists["Tải xuống"]?.apply {
            clear()
            addAll(scanned.map { it.uri })
        }
        renderMiniPlayer()
    }

    private fun pickAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, PICK_AUDIO_REQUEST)
    }

    private fun activeTracks(): List<Track> = when (currentSource) {
        Source.ONLINE -> onlineCatalog()
        Source.DOWNLOAD -> downloadTracks
    }

    private fun currentTrack(): Track? = activeTracks().getOrNull(currentIndex)

    private fun onlineCatalog(): List<Track> = (youtubeTracks + seedOnlineTracks).distinctBy { it.uri }

    private fun allTracks(): List<Track> = onlineCatalog() + downloadTracks

    private fun filteredHomeTracks(): List<Track> {
        return when (selectedHomeChip) {
            "Thư giãn" -> allTracks().filter { it.mood == "Thư giãn" }
            "Dễ ngủ" -> allTracks().filter { it.mood == "Dễ ngủ" }
            "Nạp năng lượng" -> allTracks().filter { it.mood == "Nạp năng lượng" }
            "Yêu thích" -> allTracks().filter { favoriteUris.contains(it.uri) }
            "Đã tải xuống" -> downloadTracks
            else -> allTracks()
        }.ifEmpty { allTracks() }
    }

    private fun libraryTracks(): List<Track> {
        var tracks = when (libraryMode) {
            "Nhạc trong máy" -> downloadTracks
            "Đã tải xuống" -> downloadTracks
            "Yêu thích" -> allTracks().filter { favoriteUris.contains(it.uri) }
            "Nghe gần đây" -> recentTracks
            else -> allTracks()
        }
        tracks = when (libraryFilter) {
            "Online" -> tracks.filter { it.source == Source.ONLINE }
            "Download", "Local file" -> tracks.filter { it.source == Source.DOWNLOAD }
            else -> tracks
        }
        return when (librarySort) {
            "Cũ nhất" -> tracks.reversed()
            "A-Z" -> tracks.sortedBy { it.title.lowercase() }
            "Nghe nhiều nhất" -> tracks.sortedByDescending { playCounts[it.uri] ?: 0 }
            else -> tracks
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                return cursor.getString(index)?.substringBeforeLast(".")
            }
        }
        return null
    }

    private fun loadArtwork(image: ImageView, fallback: TextView?, track: Track?) {
        image.setImageDrawable(null)
        val artwork = track?.artworkUri
        image.contentDescription = artwork.orEmpty()
        if (artwork.isNullOrBlank()) {
            image.visibility = View.GONE
            fallback?.visibility = View.VISIBLE
            fallback?.text = track?.title?.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
            return
        }
        if (artwork.startsWith("http://") || artwork.startsWith("https://")) {
            val cached = remoteArtworkCache[artwork]
            if (cached != null) {
                image.visibility = View.VISIBLE
                fallback?.visibility = View.GONE
                image.setImageBitmap(cached)
                return
            }
            image.visibility = View.GONE
            fallback?.visibility = View.VISIBLE
            fallback?.text = track?.title?.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
            Thread {
                val bitmap = runCatching {
                    val connection = (URL(artwork).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8_000
                        readTimeout = 10_000
                    }
                    connection.inputStream.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
                if (bitmap != null) {
                    remoteArtworkCache[artwork] = bitmap
                    runOnUiThread {
                        if (image.contentDescription == artwork) {
                            image.visibility = View.VISIBLE
                            fallback?.visibility = View.GONE
                            image.setImageBitmap(bitmap)
                        }
                    }
                }
            }.start()
            return
        }
        val artworkUri = Uri.parse(artwork)
        val canReadArtwork = runCatching {
            contentResolver.openInputStream(artworkUri)?.use { }
            true
        }.getOrDefault(false)
        if (!canReadArtwork) {
            image.visibility = View.GONE
            fallback?.visibility = View.VISIBLE
            fallback?.text = track?.title?.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
            return
        }
        image.visibility = View.VISIBLE
        fallback?.visibility = View.GONE
        runCatching {
            image.setImageURI(artworkUri)
        }.onFailure {
            image.visibility = View.GONE
            fallback?.visibility = View.VISIBLE
        }
    }

    private fun artworkBox(size: Int): FrameLayout {
        val frame = FrameLayout(this).apply {
            background = roundedGradient(PRIMARY_DARK, ACCENT, dp(18), PRIMARY)
            elevation = dp(6).toFloat()
        }
        val image = ImageView(this).apply {
            tag = ARTWORK_IMAGE_TAG
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        frame.addView(image, FrameLayout.LayoutParams(size, size))
        frame.clipToOutline = true
        val letter = TextView(this).apply {
            tag = ARTWORK_LETTER_TAG
            text = "M"
            textSize = if (size > dp(120)) 68f else if (size > dp(70)) 38f else 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        frame.addView(letter, FrameLayout.LayoutParams(size, size))
        frame.layoutParams = LinearLayout.LayoutParams(size, size)
        return frame
    }

    private fun sectionHeader(title: String, subtitle: String, action: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val labels = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
            }
            labels.addView(text(title, 20f, true, Color.WHITE))
            labels.addView(text(subtitle, 13f, false, 0xB3FFFFFF.toInt()))
            addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(iconButton("▶") { action() })
        }
    }

    private fun pageTitle(title: String, subtitle: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, 29f, true, Color.WHITE))
            addView(text(subtitle, 14f, false, 0xB3FFFFFF.toInt()).withTopMargin(2))
        }
    }

    private fun chipScroller(items: List<String>, selected: String, onClick: (String) -> Unit): HorizontalScrollView {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        items.forEach { value ->
            row.addView(chip(value, selected == value) { onClick(value) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46)).apply {
                marginEnd = dp(8)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
    }

    private fun chip(label: String, active: Boolean, action: () -> Unit): Button {
        return actionButton(label, action).apply {
            textSize = 13.5f
            maxLines = 1
            setPadding(dp(14), 0, dp(14), 0)
            setTextColor(if (active) Color.WHITE else 0xDDFFFFFF.toInt())
            background = if (active) {
                roundedGradient(PRIMARY_DARK, PRIMARY, dp(22), 0x55FFFFFF)
            } else {
                roundedDrawable(0x33FFFFFF, dp(22), 0x22FFFFFF)
            }
        }
    }

    private fun settingsRow(title: String, subtitle: String): LiquidGlassPanel {
        return glassCard(CARD_GLASS).apply {
            addView(text(title, 16f, true, Color.WHITE))
            addView(text(subtitle, 13f, false, TEXT_MUTED).withTopMargin(2))
        }
    }

    private fun settingsRow(title: String, subtitle: String, action: () -> Unit): LiquidGlassPanel {
        return settingsRow(title, subtitle).apply {
            setOnClickListener { action() }
            addView(text("Chạm để thay đổi", 11f, false, PRIMARY).withTopMargin(6))
        }
    }

    private fun emptyCard(title: String, subtitle: String): LiquidGlassPanel {
        return glassCard(CARD_GLASS).apply {
            addView(text(title, 16f, true, Color.WHITE))
            addView(text(subtitle, 13f, false, TEXT_MUTED).withTopMargin(2))
        }
    }

    private fun glassCard(color: Int): LiquidGlassPanel {
        return liquidGlassPanel(dp(28), LinearLayout.VERTICAL, color).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            elevation = dp(10).toFloat()
        }
    }

    private fun liquidGlassPanel(
        radius: Int,
        orientation: Int,
        fallbackColor: Int = CARD_GLASS
    ): LiquidGlassPanel {
        return LiquidGlassPanel(this, radius, fallbackColor).apply {
            this.orientation = orientation
            bindToLiquidSource()
        }
    }

    private fun liquidGlassButton(
        label: String,
        radius: Int,
        sizeSp: Float,
        textColor: Int = Color.WHITE,
        action: () -> Unit
    ): Button {
        return actionButton(label, action).apply {
            textSize = sizeSp
            setTextColor(textColor)
            gravity = Gravity.CENTER
            minimumHeight = dp(42)
            minimumWidth = dp(42)
            maxLines = 1
            includeFontPadding = false
            setPadding(dp(8), 0, dp(8), dp(1))
            background = liquidGlassDrawable(radius, 0x12111117)
            elevation = dp(8).toFloat()
        }
    }

    private fun text(value: String, sizeSp: Float, bold: Boolean, color: Int): TextView {
        return TextView(this).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = true
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    private fun pillText(value: String): TextView {
        return text(value, 12f, true, Color.WHITE).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = roundedDrawable(0x3321C4B8, dp(18), 0x6631D6CA)
        }
    }

    private fun iconButton(label: String, action: () -> Unit): Button {
        return actionButton(label, action).apply {
            textSize = 17f
            setTextColor(Color.WHITE)
            background = roundedDrawable(0x22FFFFFF, dp(22), 0x33FFFFFF)
        }
    }

    private fun fullIconButton(label: String, action: () -> Unit): Button {
        return iconButton(label, action).apply {
            textSize = 11f
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(44)).apply {
                leftMargin = dp(2)
                rightMargin = dp(2)
            }
        }
    }

    private fun primaryActionButton(label: String, action: () -> Unit): Button {
        return actionButton(label, action).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            background = roundedGradient(PRIMARY_DARK, ACCENT, dp(24), 0x66FFFFFF)
        }
    }

    private fun glassActionButton(label: String, action: () -> Unit): View {
        return liquidGlassButton(label, dp(22), 14f, Color.WHITE, action)
    }

    private fun controlButton(
        label: String,
        primary: Boolean = false,
        weight: Float = 1f,
        action: () -> Unit
    ): View {
        return liquidGlassButton(label, dp(24), if (primary) 13f else 11f, Color.WHITE, action).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), weight).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            }
        }
    }

    private fun rowIconButton(label: String, action: () -> Unit): Button {
        return actionButton(label, action).apply {
            textSize = 15f
            setTextColor(if (label == "♥") ACCENT else Color.WHITE)
            background = liquidGlassDrawable(dp(22), 0x44FFFFFF)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginStart = dp(4)
            }
        }
    }

    private fun squareIconButton(label: String, action: () -> Unit): Button {
        return iconButton(label, action).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginStart = dp(6)
            }
        }
    }

    private fun actionButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 15f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            isAllCaps = false
            minHeight = 0
            minWidth = 0
            minimumHeight = 0
            minimumWidth = 0
            minEms = 0
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { action() }
        }
    }

    private fun miniControlButton(label: String, action: () -> Unit): Button {
        return actionButton(label, action).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = liquidGlassDrawable(dp(22), 0x5520222A)
        }
    }

    private fun roundedDrawable(color: Int, radius: Int, stroke: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            setStroke(dp(1), stroke)
        }
    }

    private fun roundedGradient(start: Int, end: Int, radius: Int, stroke: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(start, end)
        ).apply {
            cornerRadius = radius.toFloat()
            setStroke(dp(1), stroke)
        }
    }

    private fun liquidGlassDrawable(radius: Int, base: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0x30FFFFFF, 0x14FFFFFF, base and 0x33FFFFFF, 0x10FFFFFF)
        ).apply {
            cornerRadius = radius.toFloat()
            setStroke(dp(2), 0xF2FFFFFF.toInt())
        }
    }

    private fun frostedGlassDrawable(radius: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xE0181A20.toInt(), 0xD012141A.toInt(), 0xC4142A2E.toInt())
        ).apply {
            cornerRadius = radius.toFloat()
            setStroke(dp(1), 0xAAFFFFFF.toInt())
        }
    }

    private fun dialogGlassDrawable(radius: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xF020222A.toInt(), 0xEA111318.toInt(), 0xE41B3033.toInt())
        ).apply {
            cornerRadius = radius.toFloat()
            setStroke(dp(2), 0xE6FFFFFF.toInt())
        }
    }

    private fun simpleSeekListener(): SeekBar.OnSeekBarChangeListener {
        return object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) player?.seekTo(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                userSeeking = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                userSeeking = false
                seekBar?.progress?.let { player?.seekTo(it) }
            }
        }
    }

    private fun configureWindow() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = BACKGROUND_BOTTOM
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = 0
        }
    }

    private fun View.withTopMargin(top: Int): View {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(top)
        }
        return this
    }

    private fun fullFrameParams(): FrameLayout.LayoutParams {
        return FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    private fun miniPlayerParams(): FrameLayout.LayoutParams {
        return FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(72),
            Gravity.BOTTOM
        ).apply {
            leftMargin = dp(14)
            rightMargin = dp(14)
            bottomMargin = dp(82)
        }
    }

    private fun bottomNavParams(): FrameLayout.LayoutParams {
        return FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(68),
            Gravity.BOTTOM
        ).apply {
            leftMargin = dp(16)
            rightMargin = dp(16)
            bottomMargin = dp(10)
        }
    }

    private fun weightedButtonParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, dp(54), 1f).apply {
            marginEnd = dp(8)
        }
    }

    private fun bannerParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(132)).apply {
            topMargin = dp(10)
            bottomMargin = dp(10)
        }
    }

    private fun sectionParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(12)
            bottomMargin = dp(8)
        }
    }

    private fun tightSectionParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(6)
            bottomMargin = dp(6)
        }
    }

    private fun formatFromMime(mime: String): String {
        return when {
            mime.contains("mpeg", true) -> "MP3"
            mime.contains("mp4", true) -> "M4A"
            mime.contains("wav", true) -> "WAV"
            mime.contains("aac", true) -> "AAC"
            else -> "Local"
        }
    }

    private fun greetingText(): String {
        return when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..10 -> "Chào buổi sáng"
            in 11..17 -> "Chào buổi chiều"
            else -> "Chào buổi tối"
        }
    }

    private fun List<*>.indicesOrZero(): IntRange = if (isEmpty()) 0..0 else indices

    private fun formatTime(ms: Int): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(28)
    }

    private data class Track(
        val title: String,
        val artist: String,
        val album: String,
        val uri: String,
        val artworkUri: String?,
        val durationMs: Long,
        val source: Source,
        val contentType: String,
        val mood: String,
        val format: String
    )

    private enum class Page {
        HOME,
        LIBRARY,
        SEARCH,
        SETTINGS
    }

    private enum class Source {
        ONLINE,
        DOWNLOAD
    }

    private enum class PlaybackState {
        IDLE,
        LOADING,
        PLAYING,
        PAUSED,
        ERROR
    }

    private class AuroraFrameLayout(context: android.content.Context) : FrameLayout(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            setWillNotDraw(false)
            setBackgroundColor(Color.BLACK)
        }

        override fun onDraw(canvas: Canvas) {
            val viewWidth = width.toFloat()
            val viewHeight = height.toFloat()
            val mode = context
                .getSharedPreferences("music_glass_state", android.content.Context.MODE_PRIVATE)
                .getString(KEY_THEME, "Glass tối")
                .orEmpty()
            val topColor = if (mode == "Light" || mode.contains("sáng", ignoreCase = true)) 0xFF09131A.toInt() else BACKGROUND_TOP
            val bottomColor = if (mode == "Light" || mode.contains("sáng", ignoreCase = true)) 0xFF102B33.toInt() else BACKGROUND_BOTTOM
            canvas.drawColor(Color.BLACK)
            paint.alpha = 255
            paint.shader = LinearGradient(
                0f,
                0f,
                viewWidth,
                viewHeight,
                topColor,
                bottomColor,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, viewWidth, viewHeight, paint)
            paint.shader = null
            paint.alpha = 255

            paint.color = 0x4418213A
            canvas.drawCircle(viewWidth * 0.70f, viewHeight * 0.14f, viewWidth * 0.24f, paint)
            paint.color = 0x44B01242
            canvas.drawCircle(viewWidth * 0.18f, viewHeight * 0.40f, viewWidth * 0.26f, paint)
            paint.color = 0x4406AFA8
            canvas.drawCircle(viewWidth * 0.72f, viewHeight * 0.78f, viewWidth * 0.27f, paint)
        }
    }

    private inner class LiquidGlassPanel(
        context: android.content.Context,
        private val radius: Int,
        fallbackColor: Int
    ) : FrameLayout(context) {
        private val glass = LiquidGlassView(context)
        private val contentLayer = LinearLayout(context)
        private var redirectAdds = false
        private var contentReady = false

        var orientation: Int
            get() = contentLayer.orientation
            set(value) {
                contentLayer.orientation = value
            }

        var gravity: Int
            get() = contentLayer.gravity
            set(value) {
                contentLayer.gravity = value
            }

        init {
            clipToPadding = false
            clipChildren = false
            background = liquidGlassDrawable(radius, fallbackColor)

            glass.setCornerRadius(radius.toFloat())
            glass.setRefractionHeight(dp(18).toFloat())
            glass.setRefractionOffset(dp(64).toFloat())
            glass.setBlurRadius(8f)
            glass.setDispersion(0.72f)
            glass.setTintAlpha(0.03f)
            glass.setTouchEffectEnabled(false)
            glass.isClickable = false
            glass.isFocusable = false
            glass.isEnabled = false
            glass.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO

            contentLayer.orientation = LinearLayout.VERTICAL
            contentLayer.clipToPadding = false
            contentLayer.clipChildren = false
            contentLayer.isClickable = false
            contentLayer.isFocusable = false

            super.addView(glass, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            super.addView(contentLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            contentReady = true
            redirectAdds = true
        }

        fun bindToLiquidSource() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                post { glass.bind(liquidGlassSource) }
            } else {
                glass.visibility = View.GONE
            }
        }

        override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
            if (contentReady) {
                contentLayer.setPadding(left, top, right, bottom)
            } else {
                super.setPadding(left, top, right, bottom)
            }
        }

        override fun addView(child: View?, index: Int, params: ViewGroup.LayoutParams?) {
            if (!redirectAdds || child === glass || child === contentLayer) {
                super.addView(child, index, params)
                return
            }
            val linearParams = when (params) {
                is LinearLayout.LayoutParams -> params
                null -> LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                else -> LinearLayout.LayoutParams(params.width, params.height)
            }
            if (index >= 0) {
                contentLayer.addView(child, index, linearParams)
            } else {
                contentLayer.addView(child, linearParams)
            }
        }
    }

    private class CanvasBannerView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var track: Track? = null
        private var count: Int = 0
        private var state: PlaybackState = PlaybackState.IDLE

        fun update(track: Track?, count: Int, state: PlaybackState) {
            this.track = track
            this.count = count
            this.state = state
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val radius = h * 0.22f
            paint.alpha = 255
            paint.shader = LinearGradient(
                0f,
                0f,
                w,
                h,
                intArrayOf(0xEE10131E.toInt(), 0xCC8D173E.toInt(), 0xCC008D88.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
            paint.shader = null
            paint.alpha = 255

            paint.color = 0x2FFFFFFF
            for (i in 0..9) {
                val x = w * (0.1f + i * 0.09f)
                val top = h * 0.64f
                val wave = sin(i.toFloat()) * h * 0.12f
                canvas.drawRoundRect(x, top - wave, x + dp(context, 8), top + h * 0.18f + wave, 20f, 20f, paint)
            }

            paint.color = 0x33FFFFFF
            canvas.drawCircle(w * 0.82f, h * 0.2f, h * 0.34f, paint)
            paint.color = 0x22FFFFFF
            canvas.drawCircle(w * 0.18f, h * 0.88f, h * 0.42f, paint)

            paint.typeface = Typeface.DEFAULT_BOLD
            paint.color = Color.WHITE
            paint.textSize = dp(context, 22).toFloat()
            canvas.drawText((track?.title ?: "Liquid Canvas").take(24), dp(context, 20).toFloat(), dp(context, 50).toFloat(), paint)

            paint.typeface = Typeface.DEFAULT
            paint.color = 0xDDFFFFFF.toInt()
            paint.textSize = dp(context, 14).toFloat()
            val subtitle = track?.artist ?: "Apple Music glass x Spotify queue"
            canvas.drawText(subtitle.take(36), dp(context, 20).toFloat(), dp(context, 78).toFloat(), paint)

            paint.color = 0xEEFFFFFF.toInt()
            paint.textSize = dp(context, 13).toFloat()
            val label = if (state == PlaybackState.PLAYING) "Now playing" else "Library ready"
            canvas.drawText("$label • $count bài", dp(context, 20).toFloat(), h - dp(context, 24), paint)

            paint.color = 0x66FFFFFF
            val centerX = w - dp(context, 54)
            val centerY = h - dp(context, 42)
            for (i in 0 until 18) {
                val angle = i / 18f * Math.PI.toFloat() * 2f
                val inner = dp(context, 12).toFloat()
                val outer = dp(context, 23).toFloat() + cos(i.toFloat()) * 6f
                canvas.drawLine(
                    centerX + cos(angle) * inner,
                    centerY + sin(angle) * inner,
                    centerX + cos(angle) * outer,
                    centerY + sin(angle) * outer,
                    paint
                )
            }
        }

        private fun dp(context: android.content.Context, value: Int): Int {
            return (value * context.resources.displayMetrics.density).toInt()
        }
    }

    private class YouTubeMusicApi {
        fun search(query: String): List<Track> {
            val body = JSONObject()
                .put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "WEB_REMIX")
                            .put("clientVersion", "1.20240513.01.00")
                            .put("hl", "vi")
                            .put("gl", "VN")
                    )
                )
                .put("query", query)
                .put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D")
                .toString()

            val response = postJson(
                "https://music.youtube.com/youtubei/v1/search?key=AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8",
                body
            )
            val renderers = mutableListOf<JSONObject>()
            collectObjectsByKey(JSONObject(response), "musicResponsiveListItemRenderer", renderers)
            val seen = linkedSetOf<String>()
            return renderers.mapNotNull { renderer ->
                val videoId = firstStringByKey(renderer, "videoId") ?: return@mapNotNull null
                if (!seen.add(videoId)) return@mapNotNull null
                val texts = collectTexts(renderer)
                    .map { it.trim() }
                    .filter { it.isNotBlank() && it != "•" }
                    .distinct()
                val title = texts.firstOrNull { !it.isNoiseText() } ?: return@mapNotNull null
                val artist = texts.drop(1).firstOrNull { !it.isNoiseText() && !it.isDurationText() } ?: "YouTube Music"
                Track(
                    title = title,
                    artist = artist,
                    album = "YouTube Music",
                    uri = "$YTMUSIC_SCHEME$videoId",
                    artworkUri = firstThumbnail(renderer),
                    durationMs = 0,
                    source = Source.ONLINE,
                    contentType = "Bài hát",
                    mood = "YouTube Music",
                    format = "YT"
                )
            }.take(20)
        }

        fun resolveStreamUrl(videoId: String): String? {
            return resolveStreamUrlFromPage("https://www.youtube.com/watch?v=$videoId")
        }

        fun resolveStreamUrlFromPage(url: String): String? {
            val info = StreamInfo.getInfo(url)
            return info.audioStreams
                .filter { !it.url.isNullOrBlank() }
                .maxByOrNull { it.averageBitrate }
                ?.url
        }

        fun searchWithNewPipe(query: String): List<Track> {
            val service = NewPipe.getService("YouTube")
            val info = SearchInfo.getInfo(service.getSearchExtractor(query))
            return info.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .take(20)
                .map { item ->
                    Track(
                        title = item.name ?: "YouTube Music",
                        artist = item.uploaderName ?: "YouTube",
                        album = "YouTube",
                        uri = item.url ?: "",
                        artworkUri = item.thumbnails.firstOrNull()?.url,
                        durationMs = item.duration.coerceAtLeast(0) * 1000,
                        source = Source.ONLINE,
                        contentType = "Bài hát",
                        mood = "YouTube Music",
                        format = "YT"
                    )
                }
                .filter { it.uri.isNotBlank() }
        }

        private fun postJson(url: String, body: String): String {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Origin", "https://music.youtube.com")
                setRequestProperty("Referer", "https://music.youtube.com/")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        }

        private fun collectObjectsByKey(value: Any?, key: String, out: MutableList<JSONObject>) {
            when (value) {
                is JSONObject -> {
                    value.keys().forEach { childKey ->
                        val child = value.opt(childKey)
                        if (childKey == key && child is JSONObject) out += child
                        collectObjectsByKey(child, key, out)
                    }
                }
                is JSONArray -> for (index in 0 until value.length()) collectObjectsByKey(value.opt(index), key, out)
            }
        }

        private fun firstStringByKey(value: Any?, key: String): String? {
            when (value) {
                is JSONObject -> {
                    value.keys().forEach { childKey ->
                        val child = value.opt(childKey)
                        if (childKey == key && child is String && child.isNotBlank()) return child
                        firstStringByKey(child, key)?.let { return it }
                    }
                }
                is JSONArray -> for (index in 0 until value.length()) firstStringByKey(value.opt(index), key)?.let { return it }
            }
            return null
        }

        private fun collectTexts(value: Any?): List<String> {
            val result = mutableListOf<String>()
            fun walk(node: Any?) {
                when (node) {
                    is JSONObject -> {
                        (node.opt("text") as? String)
                            ?.takeIf { it.isNotBlank() && !it.trimStart().startsWith("{") }
                            ?.let { result += it }
                        node.keys().forEach { walk(node.opt(it)) }
                    }
                    is JSONArray -> for (index in 0 until node.length()) walk(node.opt(index))
                }
            }
            walk(value)
            return result
        }

        private fun firstThumbnail(value: Any?): String? {
            val urls = mutableListOf<String>()
            fun walk(node: Any?) {
                when (node) {
                    is JSONObject -> {
                        node.optString("url").takeIf { it.startsWith("http") }?.let { urls += it }
                        node.keys().forEach { walk(node.opt(it)) }
                    }
                    is JSONArray -> for (index in 0 until node.length()) walk(node.opt(index))
                }
            }
            walk(value)
            return urls.maxByOrNull { it.length }
        }

        private fun String.isDurationText(): Boolean = matches(Regex("\\d{1,2}:\\d{2}"))

        private fun String.isNoiseText(): Boolean {
            val normalized = lowercase(Locale.ROOT)
            return normalized in setOf("song", "songs", "video", "videos", "bài hát", "album", "playlist")
        }
    }

    private class GlassDownloader : Downloader() {
        override fun execute(request: Request): Response {
            val connection = (URL(request.url()).openConnection() as HttpURLConnection).apply {
                requestMethod = request.httpMethod()
                connectTimeout = 15_000
                readTimeout = 25_000
                instanceFollowRedirects = true
                request.headers().forEach { (key, values) ->
                    values.forEach { value -> addRequestProperty(key, value) }
                }
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android) MusicGlass/1.0")
                val data = request.dataToSend()
                if (data != null && data.isNotEmpty()) {
                    doOutput = true
                    outputStream.use { it.write(data) }
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..399) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Response(code, connection.responseMessage, connection.headerFields, body, connection.url.toString())
        }
    }

    private companion object {
        const val TAG = "MusicApp"
        const val PICK_AUDIO_REQUEST = 42
        const val AUDIO_PERMISSION_REQUEST = 77
        const val NOTIFICATION_PERMISSION_REQUEST = 78
        const val PLAYBACK_NOTIFICATION_ID = 1042
        const val PLAYBACK_CHANNEL_ID = "music_glass_playback"
        const val ACTION_PLAY_PAUSE = "com.example.musicapp.PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.musicapp.NEXT"
        const val ACTION_PREVIOUS = "com.example.musicapp.PREVIOUS"
        const val ACTION_FAVORITE = "com.example.musicapp.FAVORITE"
        const val YTMUSIC_SCHEME = "ytmusic://"
        const val KEY_FAVORITES = "favorites"
        const val KEY_SEARCH_HISTORY = "search_history"
        const val KEY_AUTOPLAY = "autoplay"
        const val KEY_NOTIFICATIONS = "notifications"
        const val KEY_THEME = "theme"
        const val KEY_QUALITY = "quality"
        const val KEY_YOUTUBE_ACCOUNT = "youtube_account"
        const val KEY_YOUTUBE_CONNECTED = "youtube_connected"
        const val KEY_PLAYLISTS = "playlists"
        const val FAVORITES_PLAYLIST = "Yêu thích"
        const val ARTWORK_IMAGE_TAG = "artwork_image"
        const val ARTWORK_LETTER_TAG = "artwork_letter"
        val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
        const val BACKGROUND_TOP = 0xFF000104.toInt()
        const val BACKGROUND_BOTTOM = 0xFF050912.toInt()
        const val CARD_GLASS = 0x8A121721.toInt()
        const val TEXT_MUTED = 0xCCFFFFFF.toInt()
        const val SELECTED = 0xAA21C4B8.toInt()
        const val INK = 0xFF12151C.toInt()
        const val MUTED = 0xFF657080.toInt()
        const val PRIMARY = 0xFF21C4B8.toInt()
        const val PRIMARY_DARK = 0xFF087B85.toInt()
        const val ACCENT = 0xFFFF4E7A.toInt()
    }
}

