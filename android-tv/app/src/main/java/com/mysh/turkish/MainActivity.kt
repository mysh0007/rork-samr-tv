package com.mysh.turkish

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.mysh.turkish.data.Api
import com.mysh.turkish.data.CatalogItem
import com.mysh.turkish.data.DeviceIdentityProvider
import com.mysh.turkish.data.EpisodeStream
import com.mysh.turkish.data.HomeData
import com.mysh.turkish.data.Reporter
import com.mysh.turkish.data.SeriesDetails
import com.mysh.turkish.data.StreamServer
import com.mysh.turkish.data.WatchProgress
import com.mysh.turkish.data.http
import com.mysh.turkish.ui.components.AnimatedSplashScreen
import com.mysh.turkish.ui.components.ErrorToast
import com.mysh.turkish.ui.components.ResolvingOverlay
import com.mysh.turkish.ui.components.RailItem
import com.mysh.turkish.ui.components.SamrNavigationRail
import com.mysh.turkish.ui.player.PlayerScreen
import com.mysh.turkish.ui.screens.BannedScreen
import com.mysh.turkish.ui.screens.ContentGridScreen
import com.mysh.turkish.ui.screens.DetailsScreen
import com.mysh.turkish.ui.screens.HomeScreen
import com.mysh.turkish.ui.screens.MaintenanceScreen
import com.mysh.turkish.ui.screens.NotificationWindow
import com.mysh.turkish.ui.screens.SearchScreen
import com.mysh.turkish.ui.screens.SettingsScreen
import com.mysh.turkish.ui.screens.UpdateOverlayScreen
import com.mysh.turkish.ui.screens.UpdatePhase
import com.mysh.turkish.ui.theme.Danger
import com.mysh.turkish.ui.theme.SamrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * MainActivity handles the lifecycle only: it boots the gate (identity
 * registration, update.php on launch / ON_RESUME / every 15 s) and routes
 * between screens. All screens are Compose, no web views anywhere.
 */
sealed class Screen {
    object Splash : Screen()
    object Home : Screen()
    object Episodes : Screen()
    object Series : Screen()
    object Favorites : Screen()
    object ContinueWatching : Screen()
    object Search : Screen()
    object Settings : Screen()
    object Details : Screen()
    object Player : Screen()
}

class MainActivity : ComponentActivity() {

    private var updateDownloadProgress by mutableStateOf<Float?>(null)
    private var updateInstalling by mutableStateOf(false)
    /** Downloaded, verified APK waiting for the «تثبيت الآن» button. */
    private var updateReadyFile by mutableStateOf<File?>(null)
    private var dismissedUpdateVersion by mutableStateOf(-1)
    private var updateErrorMessage by mutableStateOf<String?>(null)
    /** Server version whose APK turned out to be no newer than this build. */
    private var staleUpdateVersion by mutableStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SamrApp
        AppState.attach(app)
        staleUpdateVersion = getSharedPreferences("samr_update", MODE_PRIVATE)
            .getInt("stale_server_version_for_${BuildConfig.VERSION_CODE}", -1)

        // Boot: first update.php check (it also registers the device in the
        // panel), identity in the background so it never holds the splash.
        AppState.checkNow(force = true)
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { app.gate.registerIdentity() }
        }
        lifecycleScope.launch {
            delay(2600) // let the splash animation play once
            if (AppState.screen.value == Screen.Splash) {
                AppState.show(Screen.Home)
            }
        }
        val systemHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            // Report off the crashing thread, then hand the crash to the
            // system so the app dies cleanly instead of freezing on screen.
            Thread {
                AppState.registerCrash(e)
                runCatching { Thread.sleep(400) }
                systemHandler?.uncaughtException(thread, e)
            }.start()
        }

        enableEdgeToEdge()
        setContent {
            SamrTheme {
                SamrAppRoot(app)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppState.onResume()
    }

    override fun onPause() {
        super.onPause()
        AppState.onPause()
    }

    @Composable
    private fun SamrAppRoot(app: SamrApp) {
        val gate by AppState.gate.collectAsState()
        val screen by AppState.screen.collectAsState()
        val refreshing by AppState.refreshing.collectAsState()

        var home by remember { mutableStateOf(HomeData()) }
        var homeLoading by remember { mutableStateOf(true) }
        var seriesPageItems by remember { mutableStateOf(listOf<CatalogItem>()) }
        var seriesPageNum by remember { mutableStateOf(1) }
        var seriesHasMore by remember { mutableStateOf(false) }
        var episodesPageItems by remember { mutableStateOf(listOf<CatalogItem>()) }
        var episodesPageNum by remember { mutableStateOf(1) }
        var episodesHasMore by remember { mutableStateOf(false) }
        var seriesLoading by remember { mutableStateOf(true) }
        var episodesLoading by remember { mutableStateOf(true) }
        var searchQuery by remember { mutableStateOf("") }
        var searchResults by remember { mutableStateOf(listOf<CatalogItem>()) }
        var searching by remember { mutableStateOf(false) }
        var details by remember { mutableStateOf<SeriesDetails?>(null) }
        var detailsLoading by remember { mutableStateOf(false) }
        var currentEpisode by remember { mutableStateOf<CatalogItem?>(null) }
        var currentServers by remember { mutableStateOf(listOf<StreamServer>()) }
        var currentProgress by remember { mutableStateOf(0L) }
        var showNotification by remember { mutableStateOf<String?>(null) }
        var selectedRail by remember { mutableStateOf(0) }
        var focusedRail by remember { mutableStateOf(0) }

        val context = LocalContext.current

        // home fetch
        LaunchedEffect(Unit) {
            home = withContext(Dispatchers.IO) { app.content.home() }
            homeLoading = false
        }
        // pagination
        LaunchedEffect(Unit) {
            val e = runCatching { withContext(Dispatchers.IO) { app.content.episodesPage(1) } }.getOrNull()
            if (e != null) {
                episodesPageItems = e.items.distinctBy { it.id }; episodesPageNum = 1; episodesHasMore = e.has_more
            }
            episodesLoading = false
        }
        LaunchedEffect(Unit) {
            val s = runCatching { withContext(Dispatchers.IO) { app.content.seriesPage(1) } }.getOrNull()
            if (s != null) {
                seriesPageItems = s.items.distinctBy { it.id }; seriesPageNum = 1; seriesHasMore = s.has_more
            }
            seriesLoading = false
        }
        // search debounce
        LaunchedEffect(searchQuery) {
            if (searchQuery.isBlank()) {
                searchResults = emptyList(); searching = false
            } else {
                searching = true
                delay(400)
                searchResults = withContext(Dispatchers.IO) { app.content.search(searchQuery) }
                searching = false
            }
        }
        // content base follows the gate domain
        LaunchedEffect(gate.base) {
            app.content.applyBase(gate.base)
        }

        var resolvingEpisode by remember { mutableStateOf<CatalogItem?>(null) }
        var resolvingJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        var libraryTick by remember { mutableIntStateOf(0) }
        // Local lists edited in place, so removing an item never rebuilds the page.
        val favoritesList = remember { mutableStateListOf<CatalogItem>() }
        val continueList = remember { mutableStateListOf<CatalogItem>() }
        val railFocus = remember { FocusRequester() }
        LaunchedEffect(selectedRail, screen, libraryTick) {
            val fav = withContext(Dispatchers.IO) { app.store.favorites() }
            val cont = withContext(Dispatchers.IO) { app.store.continueWatching().map { it.asItem() } }
            favoritesList.clear(); favoritesList.addAll(fav)
            continueList.clear(); continueList.addAll(cont)
        }
        var playError by remember { mutableStateOf<String?>(null) }
        var playReturn by remember { mutableStateOf<Screen>(Screen.Home) }

        LaunchedEffect(playError) {
            if (playError != null) { delay(4500); playError = null }
        }
        // أثناء تجهيز الحلقة: رجوع يلغي التجهيز بدل الانتظار بلا نهاية
        if (resolvingEpisode != null) {
            BackHandler {
                resolvingJob?.cancel()
                resolvingEpisode = null
            }
        }

        fun openEpisode(item: CatalogItem) {
            if (resolvingEpisode != null) return
            resolvingEpisode = item
            playError = null
            resolvingJob = lifecycleScope.launch {
                val fromDetails = AppState.screen.value == Screen.Details
                // سقف زمني صارم: أطول من دقيقة يعني الفشل، بدل دوامة لا تنتهي
                val streams: EpisodeStream? = kotlinx.coroutines.withTimeoutOrNull(60_000L) {
                    runCatching {
                        withContext(Dispatchers.IO) { app.content.streams(item.id) }
                    }.getOrNull()
                }
                resolvingEpisode = null
                if (streams == null || streams.servers.isEmpty()) {
                    playError = "تعذّر تجهيز هذه الحلقة الآن. حاول مرة أخرى بعد قليل."
                    return@launch
                }
                currentServers = streams.servers
                currentEpisode = item
                currentProgress = app.store.progressOf(item.id)?.positionMs ?: 0L
                playReturn = if (fromDetails) Screen.Details else Screen.Home
                AppState.show(Screen.Player)
            }
        }

        fun openDetails(item: CatalogItem) {
            details = null
            detailsLoading = true
            AppState.show(Screen.Details)
            lifecycleScope.launch {
                details = runCatching { withContext(Dispatchers.IO) { app.content.seriesDetails(item.id) } }.getOrNull()
                detailsLoading = false
            }
        }

        // auto notification
        LaunchedEffect(gate.notifications) {
            if (gate.notifications.isNotEmpty() && showNotification == null) {
                showNotification = gate.notifications.first()
            }
        }

        // ---- overlays take priority over everything ----
        when {
            gate.banned -> {
                BannedScreen(reason = gate.banReason, until = gate.bannedUntil)
                return
            }
            gate.maintenance -> {
                MaintenanceScreen(message = gate.maintenanceMessage, onRetry = { AppState.checkNow(force = true) })
                return
            }
            gate.updateAvailable &&
                gate.updateVersionCode != staleUpdateVersion &&
                (gate.updateMandatory || gate.updateVersionCode != dismissedUpdateVersion) -> {
                Box(Modifier.fillMaxSize()) {
                    UpdateOverlayScreen(
                        mandatory = gate.updateMandatory,
                        versionCode = gate.updateVersionCode,
                        notes = gate.updateNotes,
                        progress = updateDownloadProgress,
                        phase = when {
                            updateInstalling -> UpdatePhase.INSTALLING
                            updateReadyFile != null -> UpdatePhase.READY
                            else -> UpdatePhase.DOWNLOADING
                        },
                        onInstall = {
                            val file = updateReadyFile
                            if (file == null || !file.exists()) {
                                updateReadyFile = null
                                updateErrorMessage = "ملف التحديث غير موجود، أعد التنزيل."
                            } else {
                                updateErrorMessage = null
                                runCatching { AppState.installUpdate(this@MainActivity, file) }
                                    .onFailure { updateErrorMessage = "تعذر فتح نافذة التثبيت: ${it.localizedMessage ?: "خطأ"}" }
                            }
                        },
                        onDownload = {
                            if (updateDownloadProgress != null || updateInstalling || updateReadyFile?.exists() == true) return@UpdateOverlayScreen
                            val url = gate.updateUrl?.trim()
                            if (url.isNullOrBlank()) {
                                updateErrorMessage = "رابط التحديث غير متوفر حالياً من السيرفر."
                                return@UpdateOverlayScreen
                            }
                            updateErrorMessage = null
                            updateDownloadProgress = 0.01f
                            lifecycleScope.launch {
                                withContext(Dispatchers.IO) {
                                    downloadAndInstall(app, url) { err ->
                                        updateErrorMessage = err
                                    }
                                }
                            }
                        },
                        onLater = if (gate.updateMandatory) null else {
                            {
                                updateErrorMessage = null
                                dismissedUpdateVersion = gate.updateVersionCode
                            }
                        },
                    )
                    updateErrorMessage?.let { err ->
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 36.dp, start = 24.dp, end = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Danger,
                            )
                        }
                    }
                }
                return
            }
        }

        if (screen == Screen.Splash) {
            AnimatedSplashScreen()
            return
        }

        val railItems = listOf(
            RailItem("الرئيسية", Icons.Filled.Home),
            RailItem("أحدث الحلقات", Icons.Filled.PlayCircle),
            RailItem("المسلسلات", Icons.Filled.Tv),
            RailItem("المفضلة", Icons.Filled.Favorite),
            RailItem("متابعة المشاهدة", Icons.Filled.History),
            RailItem("البحث", Icons.Filled.Search),
            RailItem("الإعدادات", Icons.Filled.Settings),
        )
        val railTarget = when (selectedRail) {
            0 -> Screen.Home; 1 -> Screen.Episodes; 2 -> Screen.Series
            3 -> Screen.Favorites; 4 -> Screen.ContinueWatching; 5 -> Screen.Search
            else -> Screen.Settings
        }

        if (screen == Screen.Player && currentEpisode != null) {
            BackHandler { AppState.show(playReturn) }
            currentEpisode?.let { ep ->
                PlayerScreen(
                    title = ep.title,
                    servers = currentServers,
                    startPositionMs = currentProgress,
                    hasNext = false,
                    hasPrevious = false,
                    onProgress = { pos, dur ->
                        if (dur > 0) {
                            app.store.saveProgress(
                                WatchProgress(
                                    episodeId = ep.id,
                                    title = ep.title,
                                    poster = ep.backdrop ?: ep.poster,
                                    seriesId = ep.series_id,
                                    season = ep.season,
                                    episodeNumber = ep.episode_number,
                                    positionMs = pos,
                                    durationMs = dur,
                                )
                            )
                        }
                    },
                    onEnded = { AppState.show(playReturn) },
                    onNextEpisode = null,
                    onPreviousEpisode = null,
                    onServersExhausted = {
                        playError = "تعذّر تشغيل الحلقة من جميع السيرفرات."
                        AppState.show(playReturn)
                    },
                    onBack = { AppState.show(playReturn) },
                    resolveServer = { s -> withContext(Dispatchers.IO) { app.content.resolvePending(s) } },
                    onPlaybackError = { s, detail ->
                        val http = Regex("""http=(\d+)""").find(detail)?.groupValues?.get(1)?.toIntOrNull()
                        Reporter.playbackError("exoPlayer", http, s.url.substringBefore('?'), detail, ep.id, s.name)
                    },
                )
            }
            return
        }

        BackHandler(enabled = screen == Screen.Details) { AppState.show(Screen.Home) }
        BackHandler(enabled = screen != Screen.Details && selectedRail != 0) { selectedRail = 0 }

        Row(Modifier.fillMaxSize()) {
            SamrNavigationRail(
                items = railItems,
                selectedIndex = selectedRail,
                focusedIndex = focusedRail,
                onItemFocused = { focusedRail = it },
                onItemSelected = {
                    selectedRail = it
                    if (screen == Screen.Details) AppState.show(Screen.Home)
                },
                selectedFocusRequester = railFocus,
            )
            Box(Modifier.fillMaxSize().weight(1f)) {
                if (screen == Screen.Details) {
                    DetailsScreen(
                        details = details,
                        loading = detailsLoading,
                        progressOf = { app.store.progressOf(it) },
                        isFavorite = { id -> app.store.favorites().any { it.id == id } },
                        onToggleFavorite = { item -> app.store.toggleFavorite(item) },
                        onPlayEpisode = { item -> openEpisode(item) },
                    )
                } else when (railTarget) {
                    Screen.Home -> HomeScreen(
                        data = home,
                        loading = homeLoading,
                        progressList = app.store.continueWatching(),
                        onOpenDetails = { item -> openDetails(item) },
                        onPlay = { item -> openEpisode(item) },
                        resolveBackdrop = { item ->
                            runCatching {
                                withContext(Dispatchers.IO) { app.content.seriesDetails(item.id)?.series?.backdrop }
                            }.getOrNull()
                        },
                    )
                    Screen.Episodes -> ContentGridScreen(
                        title = "أحدث الحلقات",
                        items = episodesPageItems,
                        loading = episodesLoading,
                        hasMore = episodesHasMore,
                        onLoadMore = {
                            if (!episodesLoading) {
                                episodesLoading = true
                                lifecycleScope.launch {
                                    val nextPage = episodesPageNum + 1
                                    val next = runCatching {
                                        withContext(Dispatchers.IO) { app.content.episodesPage(nextPage) }
                                    }.getOrNull()
                                    if (next != null) {
                                        val known = episodesPageItems.map { it.id }.toHashSet()
                                        val fresh = next.items.filter { known.add(it.id) }
                                        episodesPageItems = episodesPageItems + fresh
                                        episodesPageNum = nextPage
                                        episodesHasMore = next.has_more && fresh.isNotEmpty()
                                    } else {
                                        episodesHasMore = false
                                    }
                                    episodesLoading = false
                                }
                            }
                        },
                        onOpenDetails = { item -> openDetails(item) },
                        onPlay = { item -> openEpisode(item) },
                        isEpisodeGrid = true,
                    )
                    Screen.Series -> ContentGridScreen(
                        title = "المسلسلات",
                        items = seriesPageItems,
                        loading = seriesLoading,
                        hasMore = seriesHasMore,
                        onLoadMore = {
                            if (!seriesLoading) {
                                seriesLoading = true
                                lifecycleScope.launch {
                                    val nextPage = seriesPageNum + 1
                                    val next = runCatching {
                                        withContext(Dispatchers.IO) { app.content.seriesPage(nextPage) }
                                    }.getOrNull()
                                    if (next != null) {
                                        val known = seriesPageItems.map { it.id }.toHashSet()
                                        val fresh = next.items.filter { known.add(it.id) }
                                        seriesPageItems = seriesPageItems + fresh
                                        seriesPageNum = nextPage
                                        seriesHasMore = next.has_more && fresh.isNotEmpty()
                                    } else {
                                        seriesHasMore = false
                                    }
                                    seriesLoading = false
                                }
                            }
                        },
                        onOpenDetails = { item -> openDetails(item) },
                        onPlay = { item -> openEpisode(item) },
                        isEpisodeGrid = false,
                    )
                    Screen.Favorites -> ContentGridScreen(
                        title = "المفضلة",
                        items = favoritesList,
                        loading = false,
                        hasMore = false,
                        onLoadMore = {},
                        onOpenDetails = { item -> openDetails(item) },
                        onPlay = { item -> openEpisode(item) },
                        isEpisodeGrid = false,
                        onRemove = { item ->
                            favoritesList.removeAll { it.id == item.id }
                            if (app.store.favorites().any { it.id == item.id }) app.store.toggleFavorite(item)
                        },
                        onEmptied = { runCatching { railFocus.requestFocus() } },
                    )
                    Screen.ContinueWatching -> ContentGridScreen(
                        title = "متابعة المشاهدة",
                        items = continueList,
                        loading = false,
                        hasMore = false,
                        onLoadMore = {},
                        onOpenDetails = { item -> openDetails(item) },
                        onPlay = { item -> openEpisode(item) },
                        isEpisodeGrid = true,
                        onRemove = { item ->
                            continueList.removeAll { it.id == item.id }
                            app.store.removeProgress(item.id)
                        },
                        onEmptied = { runCatching { railFocus.requestFocus() } },
                    )
                    Screen.Search -> SearchScreen(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        results = searchResults,
                        searching = searching,
                        onOpenDetails = { item -> openDetails(item) },
                    )
                    Screen.Settings -> SettingsScreen(
                        shortId = gate.shortId ?: app.gate.savedShortId(),
                        hardwareId = DeviceIdentityProvider.fingerprint(app),
                        checkingForUpdate = refreshing,
                        onCheckForUpdate = { AppState.checkNow(force = true) },
                        onClearCache = {
                            lifecycleScope.launch {
                                withContext(Dispatchers.IO) { context.cacheDir.deleteRecursively() }
                            }
                        },
                        onClearContinueWatching = { app.store.clearContinueWatching() },
                        onClearFavorites = { app.store.clearFavorites() },
                    )
                    else -> {}
                }

                resolvingEpisode?.let { ResolvingOverlay(title = it.title) }
                playError?.let { ErrorToast(message = it, modifier = Modifier.align(Alignment.BottomCenter)) }

                showNotification?.let { msg ->
                    NotificationWindow(
                        message = msg,
                        onDismiss = {
                            AppState.dismissNotification(
                                gate.notifications.indexOf(msg),
                                showOnce = true,
                            )
                            showNotification = null
                        },
                    )
                }
            }
        }
    }

    private suspend fun downloadAndInstall(
        app: SamrApp,
        url: String,
        onError: (String) -> Unit,
    ) {
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", Api.USER_AGENT)
                .build()
            val dl = http.newBuilder()
                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
            dl.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    withContext(Dispatchers.Main) {
                        onError("فشل تحميل التحديث من السيرفر (رمز ${resp.code}).")
                    }
                    return
                }
                val body = resp.body
                if (body == null) {
                    withContext(Dispatchers.Main) {
                        onError("ملف التحديث فارغ من السيرفر.")
                    }
                    return
                }
                // Download into a .part file; the installer only ever sees a complete,
                // verified APK under its own name, so a second download can never
                // truncate the file the installer is reading («مشكلة في تحليل الحزمة»).
                val dir = File(cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "samr-update-${System.currentTimeMillis()}.part")
                val total = body.contentLength()
                var read = 0L
                var lastUiAt = 0L
                body.byteStream().use { input ->
                    file.outputStream().buffered(512 * 1024).use { output ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            read += n
                            // تحديث الواجهة بحد أقصى كل 250ms بدل كل دفعة (كان يبطّئ التنزيل كثيراً)
                            val now = android.os.SystemClock.uptimeMillis()
                            if (now - lastUiAt >= 250L) {
                                lastUiAt = now
                                val p = if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else -1f
                                runOnUiThread { updateDownloadProgress = p }
                            }
                        }
                        output.flush()
                    }
                }
                withContext(Dispatchers.Main) { updateDownloadProgress = if (total > 0) 1f else -1f }
                if (!file.exists() || file.length() <= 0L) {
                    withContext(Dispatchers.Main) {
                        onError("تعذر حفظ ملف التحديث على الجهاز.")
                    }
                    return
                }
                if (total > 0 && file.length() != total) {
                    file.delete()
                    withContext(Dispatchers.Main) {
                        onError("انقطع التنزيل قبل اكتماله (${file.length() / 1024} من ${total / 1024} كيلوبايت)، أعد المحاولة.")
                    }
                    return
                }
                // Guard against the update loop: if the uploaded APK is not
                // newer than this build, installing it changes nothing and the
                // prompt would come straight back.
                val apkVersion = runCatching {
                    @Suppress("DEPRECATION")
                    val info = packageManager.getPackageArchiveInfo(file.absolutePath, 0)
                    if (android.os.Build.VERSION.SDK_INT >= 28) info?.longVersionCode?.toInt()
                    else @Suppress("DEPRECATION") info?.versionCode
                }.getOrNull()
                if (apkVersion == null) {
                    file.delete()
                    withContext(Dispatchers.Main) {
                        onError("ملف التحديث على السيرفر تالف أو ليس ملف تطبيق صالح.")
                    }
                    return
                }
                if (apkVersion <= BuildConfig.VERSION_CODE) {
                    val serverVersion = AppState.gate.value.updateVersionCode
                    getSharedPreferences("samr_update", MODE_PRIVATE).edit()
                        .putInt("stale_server_version_for_${BuildConfig.VERSION_CODE}", serverVersion)
                        .apply()
                    file.delete()
                    withContext(Dispatchers.Main) {
                        staleUpdateVersion = serverVersion
                        updateErrorMessage = null
                    }
                    return
                }
                // Verified: give it its final name (old copies removed first).
                val ready = File(dir, "samr-update-$apkVersion.apk")
                dir.listFiles()?.forEach { f -> if (f != file) runCatching { f.delete() } }
                if (!file.renameTo(ready)) {
                    file.copyTo(ready, overwrite = true); file.delete()
                }
                ready.setReadable(true, false)
                // اكتمل التنزيل: يظهر زر «تثبيت الآن»، ونفتح نافذة التثبيت مرة تلقائياً
                withContext(Dispatchers.Main) {
                    updateReadyFile = ready
                    runCatching { AppState.installUpdate(this@MainActivity, ready) }
                }
            }
        } catch (e: Exception) {
            AppState.registerCrash(e)
            withContext(Dispatchers.Main) {
                onError("تعذر تنزيل أو تثبيت التحديث: ${e.localizedMessage ?: "خطأ غير متوقع"}")
            }
        } finally {
            withContext(Dispatchers.Main) {
                updateDownloadProgress = null
                updateInstalling = false
            }
        }
    }
}

private fun WatchProgress.asItem(): CatalogItem = CatalogItem(
    id = episodeId,
    title = title,
    poster = poster,
    series_id = seriesId,
    season = season,
    episode_number = episodeNumber,
)