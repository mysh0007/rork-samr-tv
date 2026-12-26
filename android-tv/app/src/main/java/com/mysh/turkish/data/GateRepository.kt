package com.mysh.turkish.data

import android.content.Context
import android.os.Build
import com.mysh.turkish.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Live gate state pulled from update.php. The app compares a freshly parsed
 * state with the current one and only publishes it when it actually differs,
 * so a 15-second poll never causes needless recomposition.
 */
@Serializable
data class GateState(
    val base: String = "https://3iskk.xyz",
    val banned: Boolean = false,
    val banReason: String? = null,
    val bannedUntil: String? = null,
    val maintenance: Boolean = false,
    val maintenanceMessage: String? = null,
    val updateAvailable: Boolean = false,
    val updateUrl: String? = null,
    val updateVersionCode: Int = 0,
    val updateMandatory: Boolean = false,
    val updateNotes: String? = null,
    val shortId: String? = null,
    val notifications: List<String> = emptyList(),
    val raw: String = "",
) {
    fun contentEquals(other: GateState): Boolean =
        base == other.base &&
            banned == other.banned && banReason == other.banReason && bannedUntil == other.bannedUntil &&
            maintenance == other.maintenance && maintenanceMessage == other.maintenanceMessage &&
            updateAvailable == other.updateAvailable && updateUrl == other.updateUrl &&
            updateVersionCode == other.updateVersionCode && updateMandatory == other.updateMandatory &&
            updateNotes == other.updateNotes &&
            notifications == other.notifications
}

@Serializable
data class IdentityResult(val ok: Boolean, val shortId: String? = null, val httpCode: Int = 0)

class GateRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("samr_gate", Context.MODE_PRIVATE)
    private val hardwareId = DeviceIdentityProvider.fingerprint(context)

    var lastState: GateState = GateState(base = savedDomain(), raw = prefs.getString("last_raw", "") ?: "")
        private set

    init {
        // آخر رد محفوظ يُطبَّق فوراً عند التشغيل (الدومين ونافذة التحديث) دون انتظار الشبكة
        prefs.getString("last_raw", null)?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { parseGate(raw, 200, persist = false) }
        }
    }

    /** fasel_domain saved from update.php (SharedPreferences), else https://3iskk.xyz. */
    fun savedDomain(): String = cleanDomain(prefs.getString("fasel_domain", null)) ?: DEFAULT_DOMAIN

    private fun cleanDomain(value: String?): String? {
        var v = value?.trim()?.trimEnd('/') ?: return null
        while (v.startsWith("https://") || v.startsWith("http://")) {
            v = v.removePrefix("https://").removePrefix("http://")
        }
        v = v.substringBefore('/').trim()
        if (v.isBlank() || !v.contains('.')) return null
        return "https://$v"
    }

    /** Short timeouts so the update window is not held up by a slow network. */
    private val gateHttp = http.newBuilder()
        .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    fun deviceModel(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    fun androidVersion(): String = Build.VERSION.RELEASE ?: ""

    /** Register the device fingerprint, then restore/save it through identity.php actions. */
    fun registerIdentity(): IdentityResult {
        // كل طلب إلى identity.php يحمل action صريحاً؛ لا يوجد طلب بلا action بعد الآن.
        val got = runCatching { getIdentity() }.getOrNull()
        val shortId = got?.firstStr("short_id") ?: savedShortId()
        val saved = runCatching { saveIdentity(shortId) }.getOrDefault(false)
        runCatching { getTempSession() }
        return IdentityResult(ok = got != null || saved, shortId = shortId, httpCode = if (got != null || saved) 200 else 0)
    }

    /** POSTs `action=<name>` (also in the query) to identity.php and parses the JSON reply. */
    private fun identityAction(action: String, fields: Map<String, String>): JsonObject? {
        val all = linkedMapOf("action" to action, "app_id" to Api.APP_ID, "hardware_id" to hardwareId)
        all.putAll(fields.filterValues { it.isNotBlank() })
        val url = buildString {
            append(Api.IDENTITY)
            append("?")
            append(all.entries.joinToString("&") { (k, v) -> "$k=" + android.net.Uri.encode(v) })
        }
        val body = kotlinx.serialization.json.JsonObject(
            all.mapValues { (_, v) -> kotlinx.serialization.json.JsonPrimitive(v) }
        ).toString().toApiJson()
        val req = Request.Builder().url(url).post(body)
            .header("User-Agent", Api.USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return try {
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val obj = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
                val okFlag = (obj?.get("ok") as? kotlinx.serialization.json.JsonPrimitive)?.content
                if (resp.code != 200 || obj == null || okFlag == "false") {
                    val err = obj?.let { (it["error"] as? kotlinx.serialization.json.JsonPrimitive)?.content }
                        ?: if (obj == null) "non_json" else "-"
                    Reporter.report(
                        ReportPayload(
                            type = "identity_${action}_failed",
                            hardware_id = hardwareId,
                            http_code = resp.code,
                            diagnostic_dump = "identity action=$action http=${resp.code} error=${err.take(200)}",
                        )
                    )
                    null
                } else obj
            }
        } catch (e: Exception) {
            Reporter.report(
                ReportPayload(
                    type = "identity_${action}_failed",
                    hardware_id = hardwareId,
                    http_code = 0,
                    diagnostic_dump = "identity action=$action http=0 error=${e.javaClass.simpleName}",
                )
            )
            null
        }
    }

    private fun JsonObject.firstStr(vararg keys: String): String? {
        val nested = listOf(this) + listOfNotNull(
            this["data"] as? JsonObject, this["identity"] as? JsonObject, this["session"] as? JsonObject,
        )
        for (o in nested) for (k in keys) {
            val v = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
            if (!v.isNullOrBlank() && v != "null") return v
        }
        return null
    }

    /** get_identity: يستعيد البصمة المحفوظة لهذا الجهاز (hardware_id + app_id). */
    fun getIdentity(): JsonObject? {
        val obj = identityAction("get_identity", emptyMap()) ?: return null
        val edit = prefs.edit()
        obj.firstStr("short_id")?.let { edit.putString("short_id", it) }
        obj.firstStr("fasel_device_id")?.let { edit.putString("fasel_device_id", it) }
        obj.firstStr("account_hash")?.let { edit.putString("account_hash", it) }
        edit.apply()
        return obj
    }

    /** save_identity: يحفظ البصمة بعد نجاح الدخول (hardware_id + fasel_device_id). */
    fun saveIdentity(shortId: String?): Boolean {
        val faselDeviceId = prefs.getString("fasel_device_id", null)?.takeIf { it.isNotBlank() }
            ?: shortId?.takeIf { it.isNotBlank() }
            ?: hardwareId
        val obj = identityAction(
            "save_identity",
            mapOf(
                "fasel_device_id" to faselDeviceId,
                "account_hash" to (prefs.getString("account_hash", null) ?: ""),
                "device_display_name" to "SAMR TV · ${deviceModel()}",
                "device_uuid" to hardwareId,
                "device_model" to deviceModel(),
                "android_version" to androidVersion(),
            ),
        ) ?: return false
        val ok = obj.firstStr("ok", "success")?.lowercase() in setOf("true", "1")
        if (ok) prefs.edit().putString("fasel_device_id", faselDeviceId).apply()
        return ok
    }

    /** get_temp_session: يجلب أو يخصّص جلسة مؤقتة للجهاز ضمن نفس app_id. */
    fun getTempSession(): JsonObject? {
        val obj = identityAction("get_temp_session", mapOf("device_uuid" to hardwareId)) ?: return null
        prefs.edit().putString("temp_session", obj.toString()).apply()
        return obj
    }

    fun tempSessionRaw(): String? = prefs.getString("temp_session", null)

    fun savedShortId(): String? = prefs.getString("short_id", null)

    private companion object {
        const val DEFAULT_DOMAIN = "https://3iskk.xyz"
    }

    /** Poll update.php and return the new state (also caches fasel_domain). */
    fun fetchUpdate(): GateState {
        val req = Request.Builder()
            .url(buildString {
                append("${Api.UPDATE}?app_id=${Api.APP_ID}&hardware_id=$hardwareId")
                append("&device_uuid=$hardwareId")
                append("&version_code=${BuildConfig.VERSION_CODE}")
                append("&current_version_code=${BuildConfig.VERSION_CODE}")
                append("&version_name=").append(android.net.Uri.encode(BuildConfig.VERSION_NAME))
                append("&app_version=").append(android.net.Uri.encode(BuildConfig.VERSION_NAME))
                append("&device_model=").append(android.net.Uri.encode(deviceModel()))
                append("&device_name=").append(android.net.Uri.encode(deviceModel()))
                append("&model=").append(android.net.Uri.encode(deviceModel()))
                append("&device_display_name=").append(android.net.Uri.encode(deviceModel()))
                append("&android_version=").append(android.net.Uri.encode(androidVersion()))
                append("&os_version=").append(android.net.Uri.encode(androidVersion()))
                append("&platform=android")
            })
            .header("User-Agent", Api.USER_AGENT)
            .get()
            .build()
        return try {
            gateHttp.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.code == 403) {
                    GateState(
                        banned = true,
                        banReason = lastState.banReason,
                        bannedUntil = lastState.bannedUntil,
                        base = lastState.base,
                        raw = text,
                    )
                } else {
                    parseGate(text, resp.code)
                }
            }
        } catch (e: Exception) {
            lastState // keep the last known-good state on network failure
        }
    }

    internal fun parseGate(text: String, httpCode: Int, persist: Boolean = true): GateState {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return lastState

        fun JsonObject.bool(vararg keys: String): Boolean =
            keys.firstNotNullOfOrNull { k ->
                when ((this[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim()?.lowercase()) {
                    "true", "1", "yes", "on" -> true
                    "false", "0", "no", "off", "" -> false
                    else -> null
                }
            } ?: false

        fun JsonObject.str(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { k ->
                (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            }

        val banObj = (root["ban"] as? JsonObject)
        val banned = root.bool("banned", "is_banned") || (banObj?.bool("is_banned") ?: false) || httpCode == 403
        val maintenance = root.bool("maintenance", "is_maintenance")

        val latest = (root["latest_version"] as? JsonObject)
        val versionCode = latest?.get("version_code")?.jsonPrimitive?.content?.toIntOrNull()
            ?: root.get("version_code")?.jsonPrimitive?.content?.toIntOrNull() ?: 0

        val notifications = mutableListOf<String>()
        when (val n = root["notifications"]) {
            is JsonArray -> for (item in n) {
                (item as? JsonObject)?.let { o ->
                    notifications.add(
                        o.str("body") ?: o.str("title") ?: o.str("message") ?: continue
                    )
                }
            }
            else -> {}
        }

        val fasel = cleanDomain(root.str("fasel_domain", "fasel", "domain"))

        val newState = GateState(
            base = fasel ?: lastState.base.ifBlank { DEFAULT_DOMAIN },
            banned = banned,
            banReason = banObj?.str("ban_reason") ?: root.str("ban_reason"),
            bannedUntil = banObj?.str("banned_until") ?: root.str("banned_until"),
            maintenance = maintenance,
            maintenanceMessage = root.str("maintenance_message", "message"),
            // Only a strictly newer build than the one installed is an update;
            // this is what stops the prompt from returning after installing.
            updateAvailable = versionCode > BuildConfig.VERSION_CODE,
            updateUrl = (latest?.str("apk_url", "download_url", "update_url", "file_url", "url", "apk", "file", "path")
                ?: root.str("update_url", "apk_url", "download_url", "url"))
                ?.takeIf { it != "null" }
                ?.let { u -> if (u.startsWith("http")) u else Api.BASE + "/" + u.trimStart('/') },
            updateVersionCode = versionCode,
            // إعداد الإصدار نفسه في اللوحة هو المرجع؛ العلم العام يُستخدم فقط إن لم يوجد إصدار
            updateMandatory = if (latest != null && (latest.containsKey("is_mandatory") || latest.containsKey("mandatory"))) {
                latest.bool("is_mandatory", "mandatory")
            } else {
                root.bool("is_mandatory", "mandatory")
            },
            updateNotes = root.str("update_notes", "notes")
                ?: latest?.str("release_notes", "notes", "changelog", "update_notes"),
            shortId = root.str("short_id") ?: savedShortId(),
            notifications = notifications,
            raw = text,
        )

        if (persist) {
            prefs.edit()
                .putString("fasel_domain", newState.base)
                .putString("last_raw", text)
                .apply()
        }
        lastState = newState
        return newState
    }
}
