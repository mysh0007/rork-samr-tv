package com.mysh.turkish

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.mysh.turkish.data.GateState
import com.mysh.turkish.data.ReportPayload
import com.mysh.turkish.data.Reporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * App-level state: gate (ban/maintenance/update/notifications) and the
 * currently displayed app screen. update.php is checked on launch, on every
 * ON_RESUME and every 15 seconds while visible; a new state is published only
 * when it actually differs from the current one.
 */
object AppState {

    private val _gate = MutableStateFlow(GateState())
    val gate: StateFlow<GateState> = _gate.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _screen = MutableStateFlow<Screen>(Screen.Splash)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private var app: SamrApp? = null
    private var pollJob: Job? = null
    private var lastCheckAt = 0L
    private var installedUpdateVersion = -1

    fun attach(application: SamrApp) {
        app = application
        // الدومين المحفوظ ونافذة التحديث من آخر رد تظهر فوراً، ثم يُحدَّث من الشبكة
        val cached = application.gate.lastState
        _gate.value = GateState(
            base = cached.base,
            updateAvailable = cached.updateAvailable,
            updateUrl = cached.updateUrl,
            updateVersionCode = cached.updateVersionCode,
            updateMandatory = cached.updateMandatory,
            updateNotes = cached.updateNotes,
            shortId = cached.shortId,
        )
        applyDomain(application, cached.base)
    }

    /** Active domain → ContentRepository, and old mirror links saved on the TV are moved to it. */
    private fun applyDomain(application: SamrApp, base: String) {
        application.content.applyBase(base)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { application.store.migrateUrls { application.content.normalizeDomain(it) } }
        }
    }

    fun show(screen: Screen) {
        _screen.value = screen
    }

    /** Full check + publish cycle. */
    fun checkNow(force: Boolean = false) {
        val application = app ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckAt < 2000) return
        lastCheckAt = now
        CoroutineScope(Dispatchers.IO).launch {
            _refreshing.value = true
            try {
                val fresh = application.gate.fetchUpdate()
                val current = _gate.value
                if (fresh.contentEquals(current)) {
                    if (fresh.raw != current.raw) _gate.value = fresh.copy(raw = current.raw)
                } else {
                    val domainChanged = fresh.base != current.base
                    _gate.value = fresh
                    if (domainChanged) applyDomain(application, fresh.base) else application.content.applyBase(fresh.base)
                }
            } finally {
                _refreshing.value = false
            }
        }
    }

    /** Re-check on every resume; schedules the 15 s background poll while up. */
    fun onResume() {
        checkNow(force = true)
        startPolling()
    }

    fun onPause() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = CoroutineScope(Dispatchers.IO).launch {
            while (isActive) {
                delay(15_000)
                checkNow(force = true)
            }
        }
    }

    fun dismissNotification(index: Int, showOnce: Boolean) {
        val g = _gate.value
        val key = "$index:${g.notifications.getOrNull(index).orEmpty().take(64)}"
        val application = app ?: return
        if (showOnce && application.store.isNotificationSeen(key)) {
            _gate.value = g.copy(notifications = g.notifications.filterIndexed { i, _ -> i != index })
            return
        }
        _gate.value = g.copy(notifications = g.notifications.filterIndexed { i, _ -> i != index })
        if (showOnce) application.store.markNotificationSeen(key)
    }

    fun registerCrash(throwable: Throwable) {
        val application = app ?: return
        Reporter.report(
            ReportPayload(
                type = "app_crash",
                device_model = application.gate.deviceModel(),
                android_version = application.gate.androidVersion(),
                diagnostic_dump = throwable.stackTraceToString().take(4000),
            )
        )
    }

    // ---- OTA update ----

    fun installUpdate(context: Context, downloadedFile: File) {
        if (!downloadedFile.exists() || downloadedFile.length() <= 0L) {
            throw IllegalStateException("ملف التحديث غير موجود أو فارغ.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(settingsIntent)
                return
            }
        }

        val authority = "${context.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(context, authority, downloadedFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        installedUpdateVersion = _gate.value.updateVersionCode
    }
}