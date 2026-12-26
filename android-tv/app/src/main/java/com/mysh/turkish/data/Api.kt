package com.mysh.turkish.data

import com.mysh.turkish.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Single source of truth for every endpoint the app talks to. */
object Api {
    const val BASE = "https://apii.muwassala.com"
    const val APP_ID = "dizihub"

    const val IDENTITY = "$BASE/identity.php"
    const val UPDATE = "$BASE/update.php"
    const val REPORT = "$BASE/report.php"

    // Content catalog (JSON) served from the same origin.
    const val CATALOG_HOME = "$BASE/catalog.php"
    const val SERIES = "$BASE/series.php"
    const val EPISODES = "$BASE/episodes.php"
    const val SEARCH = "$BASE/search.php"

    /** Rork-hosted relay (Cloudflare) that reads an episode's servers when the TV's network gets pages without a player. */
    const val RELAY = "https://samr-tv.rork.app/resolve"

    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
}

val Json_format = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
}

val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .build()

fun String.toApiJson(mediaType: String = "application/json; charset=utf-8") =
    toRequestBody(mediaType.toMediaType())

@Serializable
data class CatalogItem(
    val id: String,
    val title: String = "",
    val poster: String? = null,
    val backdrop: String? = null,
    val overview: String? = null,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val season: Int? = null,
    val episode_number: Int? = null,
    val series_id: String? = null,
)

@Serializable
data class CatalogPage(
    val items: List<CatalogItem> = emptyList(),
    val page: Int = 1,
    val has_more: Boolean = false,
)

@Serializable
data class EpisodeStream(
    val servers: List<StreamServer> = emptyList(),
    val series_id: String? = null,
    val season: Int? = null,
    val episode_number: Int? = null,
)

@Serializable
data class StreamServer(
    val name: String = "server",
    val url: String,
    val quality: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

@Serializable
data class ReportPayload(
    val app_id: String = Api.APP_ID,
    val type: String,
    val hardware_id: String? = null,
    val device_uuid: String? = null,
    val app_version: String? = null,
    val version_code: Int? = null,
    val device_model: String? = null,
    val android_version: String? = null,
    val http_code: Int? = null,
    /** playback_error only: watchUrl | embedUrl | hostIframe | streamExtract | exoPlayer */
    val stage: String? = null,
    val failed_url: String? = null,
    val episode_url: String? = null,
    val server_name: String? = null,
    val diagnostic_dump: String? = null,
)

/**
 * report.php rejects reports without hardware_id / device_uuid, so every report
 * is completed here with the device identity, app_id and version.
 */
object Reporter {
    @Volatile
    var hardwareId: String? = null
        private set

    fun init(hw: String) {
        hardwareId = hw
    }

    private fun complete(p: ReportPayload): ReportPayload {
        val hw = p.hardware_id?.takeIf { it.isNotBlank() } ?: hardwareId
        return p.copy(
            app_id = Api.APP_ID,
            hardware_id = hw,
            device_uuid = p.device_uuid ?: hw,
            app_version = p.app_version ?: BuildConfig.VERSION_NAME,
            version_code = p.version_code ?: BuildConfig.VERSION_CODE,
            device_model = p.device_model ?: "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim(),
            android_version = p.android_version ?: android.os.Build.VERSION.RELEASE,
        )
    }

    /** Blocking; call from a background thread. */
    fun report(payload: ReportPayload) {
        val full = complete(payload)
        if (full.hardware_id.isNullOrBlank()) return
        val body = Json_format.encodeToString(ReportPayload.serializer(), full).toApiJson()
        val req = Request.Builder()
            .url("${Api.REPORT}?app_id=${Api.APP_ID}")
            .post(body)
            .header("User-Agent", Api.USER_AGENT)
            .header("Accept", "application/json")
            .build()
        runCatching { http.newCall(req).execute().use { it.code } }
    }

    /** Safe from any thread. */
    fun reportAsync(payload: ReportPayload) {
        Thread { report(payload) }.apply { isDaemon = true }.start()
    }

    fun playbackError(
        stage: String,
        httpCode: Int?,
        failedUrl: String?,
        detail: String,
        episodeUrl: String? = null,
        serverName: String? = null,
    ) {
        reportAsync(
            ReportPayload(
                type = "playback_error",
                stage = stage,
                http_code = httpCode,
                failed_url = failedUrl,
                episode_url = episodeUrl,
                server_name = serverName,
                diagnostic_dump = "stage=$stage http=${httpCode ?: "-"} url=${failedUrl.orEmpty()} :: ${detail.take(1200)}",
            )
        )
    }
}