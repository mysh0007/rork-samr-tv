package com.mysh.turkish.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** In-memory cookie jar shared by the whole 3iskk → gate → host chain. */
private object MemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val list = store.getOrPut(url.host) { mutableListOf() }
        synchronized(list) {
            cookies.forEach { c -> list.removeAll { it.name == c.name && it.path == c.path }; list.add(c) }
        }
    }
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return store.values.flatMap { l -> synchronized(l) { l.toList() } }
            .filter { it.expiresAt > now && it.matches(url) }
    }
}

/** Thrown inside the stream chain to carry the failing stage for the report. */
private class StageFailure(val stage: String, val httpCode: Int?, val url: String?, msg: String) : Exception(msg)

class ContentRepository(private val context: Context) {

    @Volatile
    var base: String = "https://3iskk.xyz"
        private set

    /** Hosts the site used before (old mirrors); their content links are moved to [base]. */
    private val formerHosts = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    fun applyBase(newBase: String) {
        val clean = newBase.trim().trimEnd('/')
        if (clean.startsWith("http")) {
            Uri.parse(base).host?.lowercase()?.let { old ->
                if (!old.equals(Uri.parse(clean).host, ignoreCase = true)) formerHosts.add(old)
            }
            base = clean
            TvImageLoader.setReferer("$clean/")
        }
    }

    private fun isMirrorHost(host: String): Boolean {
        val h = host.lowercase()
        return h in formerHosts || MIRROR_MARKERS.any { h.contains(it) }
    }

    /**
     * Moves a series/episode/page link of any old mirror (ww4.3ick.club, …) onto the
     * active domain from update.php, keeping the same path. Gate/embed/host links
     * (e.g. aa.3isk.icu/…php, /embed/) are left untouched.
     */
    fun normalizeDomain(url: String?): String? {
        if (url.isNullOrBlank()) return url
        val raw = url.trim().let { if (it.startsWith("//")) "https:$it" else it }
        if (!raw.startsWith("http")) return raw
        val u = runCatching { Uri.parse(raw) }.getOrNull() ?: return raw
        val host = u.host?.lowercase() ?: return raw
        val active = Uri.parse(base).host?.lowercase() ?: return raw
        if (host == active || !isMirrorHost(host)) return raw
        val path = u.encodedPath.orEmpty()
        if (path.isNotEmpty() && path != "/" && !CONTENT_PATH.containsMatchIn(path)) return raw
        val rest = path.ifEmpty { "/" } +
            (u.encodedQuery?.let { "?$it" } ?: "") +
            (u.encodedFragment?.let { "#$it" } ?: "")
        return base.trimEnd('/') + rest
    }

    private fun abs(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val u = url.trim()
        return when {
            u.startsWith("http://") || u.startsWith("https://") -> normalizeDomain(u)
            u.startsWith("//") -> normalizeDomain("https:$u")
            else -> base.trimEnd('/') + "/" + u.trimStart('/')
        }
    }

    /** OkHttp with cookies + redirects; used for the catalogue and the whole stream chain. */
    private val streamHttp: OkHttpClient = http.newBuilder()
        .cookieJar(MemoryCookieJar)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private data class HttpResult(val code: Int, val body: String, val finalUrl: String, val hops: List<String> = emptyList())

    /** Hosts a redirect chain passed through (e.g. 3iskk.xyz→ww4.3ick.club) for the report. */
    private fun redirectHops(r: okhttp3.Response): List<String> {
        val chain = ArrayList<String>()
        var p: okhttp3.Response? = r
        while (p != null) { chain.add(0, "${p.code}@${p.request.url.host}"); p = p.priorResponse }
        return if (chain.size > 1) chain else emptyList()
    }

    private fun get(url: String, referer: String?, accept: String = HTML_ACCEPT): HttpResult {
        val b = Request.Builder().url(url)
            .header("User-Agent", Api.USER_AGENT)
            .header("Accept", accept)
            .header("Accept-Language", "ar,en-US;q=0.9,en;q=0.8")
        if (!referer.isNullOrBlank()) b.header("Referer", referer)
        streamHttp.newCall(b.build()).execute().use { r ->
            return HttpResult(r.code, r.body?.string().orEmpty(), r.request.url.toString(), redirectHops(r))
        }
    }

    private fun post(url: String, fields: Map<String, String>, referer: String): HttpResult {
        val body = okhttp3.FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val b = Request.Builder().url(url).post(body)
            .header("User-Agent", Api.USER_AGENT)
            .header("Referer", referer)
            .header("Accept", HTML_ACCEPT)
            .header("Accept-Language", "ar,en-US;q=0.9,en;q=0.8")
        originOf(referer)?.let { b.header("Origin", it) }
        streamHttp.newCall(b.build()).execute().use { r ->
            return HttpResult(r.code, r.body?.string().orEmpty(), r.request.url.toString(), redirectHops(r))
        }
    }

    private fun originOf(url: String?): String? = runCatching {
        val u = Uri.parse(url)
        if (u.scheme != null && u.host != null) "${u.scheme}://${u.host}" else null
    }.getOrNull()

    /** Catalogue pages: plain HTTP only (no WebView on 3iskk). */
    private fun fetchHtml(url: String, referer: String = "$base/"): String? {
        return try {
            val r = get(url, referer)
            val blocked = r.code !in 200..299 ||
                r.body.contains("Just a moment", ignoreCase = true) ||
                r.body.contains("cf-browser-verification", ignoreCase = true)
            if (blocked) {
                Reporter.reportAsync(
                    ReportPayload(
                        type = "parse_error",
                        http_code = r.code,
                        failed_url = url,
                        diagnostic_dump = "GET $url blocked/failed (${r.code})",
                    )
                )
                null
            } else r.body
        } catch (e: Exception) {
            Reporter.reportAsync(
                ReportPayload(
                    type = "parse_error",
                    failed_url = url,
                    diagnostic_dump = "HTML GET $url exception: ${e.javaClass.simpleName} ${e.message.orEmpty().take(160)}",
                )
            )
            null
        }
    }

    private fun isBadImage(url: String?): Boolean {
        if (url.isNullOrBlank()) return true
        val lower = url.lowercase()
        return lower.contains("logo") ||
            lower.contains("placeholder") ||
            lower.contains("default") ||
            lower.contains("favicon") ||
            lower.startsWith("data:image")
    }

    private fun extractBgUrl(style: String?): String? {
        if (style.isNullOrBlank()) return null
        val match = Regex("""url\(['"]?([^'")]+)['"]?\)""", RegexOption.IGNORE_CASE).find(style)
        return match?.groupValues?.getOrNull(1)
    }

    private fun extractImage(el: Element): String? {
        val imgs = el.select("img")
        val attrs = listOf("data-image", "data-img", "data-src", "data-lazy-src", "data-original", "data-bg", "data-background")
        for (img in imgs) {
            for (attr in attrs) {
                val v = img.attr(attr).takeIf { !isBadImage(it) }
                if (v != null) return abs(v)
            }
            val bg = extractBgUrl(img.attr("style")).takeIf { !isBadImage(it) }
            if (bg != null) return abs(bg)
        }
        val holders = listOf(el) + el.select("div, a, span, figure")
        for (h in holders) {
            for (attr in attrs) {
                val v = h.attr(attr).takeIf { !isBadImage(it) }
                if (v != null) return abs(v)
            }
            val bg = extractBgUrl(h.attr("style")).takeIf { !isBadImage(it) }
            if (bg != null) return abs(bg)
        }
        for (img in imgs) {
            val src = img.attr("src").takeIf { !isBadImage(it) }
            if (src != null) return abs(src)
        }
        return null
    }

    private fun extractEpisodeNumber(title: String, url: String): Int? {
        Regex("""episode-(\d+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        Regex("""الحلقة\s*(\d+)""").find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return null
    }

    private fun parseCards(doc: Document, isEpisode: Boolean): List<CatalogItem> {
        val boxes = doc.select(
            ".type_item_box, article, .postBlock, .MovieBlock, .block-post, .post-item, .item, .GridItem, .video-item, .series-item"
        )
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<CatalogItem>()

        for (box in boxes) {
            val a = box.selectFirst("a[href]") ?: continue
            val href = abs(a.attr("href")) ?: continue
            if (href.endsWith("#") || href == "$base/" || href == base || !seen.add(href)) continue

            val rawTitle = box.selectFirst("h2, h3, h4, .title, .info h2, .info h3")?.text()
                ?.takeIf { it.isNotBlank() }
                ?: a.attr("title").takeIf { it.isNotBlank() }
                ?: a.text().trim()
            if (rawTitle.isBlank()) continue

            val img = extractImage(box)
            val epNum = if (isEpisode) extractEpisodeNumber(rawTitle, href) else null

            result.add(
                CatalogItem(
                    id = href,
                    title = rawTitle,
                    poster = img,
                    backdrop = img,
                    episode_number = epNum,
                )
            )
        }

        // خطة بديلة إذا اختلفت أسماء الكلاسات في قالب الموقع
        if (result.isEmpty()) {
            val links = doc.select("a[href] img").mapNotNull { it.closest("a") }
            for (a in links) {
                val href = abs(a.attr("href")) ?: continue
                if (href.contains("#") || href == "$base/" || href == base || !seen.add(href)) continue
                val title = a.attr("title").ifBlank { a.text().trim() }
                    .ifBlank { a.selectFirst("img")?.attr("alt").orEmpty().trim() }
                if (title.isBlank()) continue
                val img = extractImage(a)
                result.add(
                    CatalogItem(
                        id = href,
                        title = title,
                        poster = img,
                        backdrop = img,
                        episode_number = if (isEpisode) extractEpisodeNumber(title, href) else null,
                    )
                )
            }
        }
        return result
    }

    fun home(): HomeData {
        var episodes = episodesPage(1).items
        var series = seriesPage(1).items

        // خطة بديلة من الصفحة الرئيسية إذا لم ترجع الأقسام شيئاً
        if (episodes.isEmpty() && series.isEmpty()) {
            val html = fetchHtml("$base/")
            if (!html.isNullOrBlank()) {
                val all = parseCards(Jsoup.parse(html, base), isEpisode = false)
                episodes = all.filter { it.id.contains("episode", true) || it.title.contains("الحلقة") }.ifEmpty { all }
                series = all.filterNot { it.id.contains("episode", true) || it.title.contains("الحلقة") }.ifEmpty { all }
            }
        }

        val hero = series.firstOrNull() ?: episodes.firstOrNull()
        return HomeData(
            hero = hero,
            continueWatching = emptyList(),
            latestEpisodes = episodes.take(20),
            latestSeries = series.take(20),
        )
    }

    fun seriesPage(page: Int): CatalogPage {
        val candidates = if (page <= 1) {
            listOf("$base/w-srs/", "$base/series/", "$base/tvshows/", "$base/")
        } else {
            listOf("$base/w-srs/page/$page/", "$base/series/page/$page/", "$base/page/$page/")
        }
        for (url in candidates) {
            val html = fetchHtml(url) ?: continue
            val doc = Jsoup.parse(html, base)
            val items = parseCards(doc, isEpisode = false)
            if (items.isNotEmpty()) {
                val hasMore = doc.select("a.next, .pagination a[href*='/page/'], .nav-links a.next").isNotEmpty() || items.size >= 12
                return CatalogPage(items, page, hasMore)
            }
        }
        return CatalogPage(emptyList(), page, false)
    }

    fun episodesPage(page: Int): CatalogPage {
        if (page <= 1) {
            // The homepage lists the newest aired episodes first; /w-hlqat/ is
            // ordered by upload and mixes in back-catalog episodes.
            val homeEps = fetchHtml("$base/")?.let { html ->
                parseCards(Jsoup.parse(html, base), isEpisode = true)
                    .filter { it.id.contains("/episodes/") || it.id.contains("episode", true) }
            }.orEmpty()
            val listEps = fetchHtml("$base/w-hlqat/")?.let { html ->
                parseCards(Jsoup.parse(html, base), isEpisode = true)
            }.orEmpty()
            val merged = (homeEps + listEps).distinctBy { it.id }
            if (merged.isNotEmpty()) return CatalogPage(merged, 1, true)
        }
        val candidates = if (page <= 1) {
            listOf("$base/w-hlqat/", "$base/episodes/", "$base/")
        } else {
            listOf("$base/w-hlqat/page/$page/", "$base/episodes/page/$page/", "$base/page/$page/")
        }
        for (url in candidates) {
            val html = fetchHtml(url) ?: continue
            val doc = Jsoup.parse(html, base)
            val items = parseCards(doc, isEpisode = true)
            if (items.isNotEmpty()) {
                val hasMore = doc.select("a.next, .pagination a[href*='/page/'], .nav-links a.next").isNotEmpty() || items.size >= 12
                return CatalogPage(items, page, hasMore)
            }
        }
        return CatalogPage(emptyList(), page, false)
    }

    fun search(query: String): List<CatalogItem> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val encoded = Uri.encode(q)
        val urls = listOf("$base/?s=$encoded", "$base/search/$encoded/")

        for (url in urls) {
            val html = fetchHtml(url) ?: continue
            val doc = Jsoup.parse(html, base)
            val cards = parseCards(doc, isEpisode = false)
            if (cards.isNotEmpty()) return cards
        }
        return emptyList()
    }

    fun seriesDetails(id: String): SeriesDetails? {
        val url = abs(id) ?: return null
        val html = fetchHtml(url) ?: return null
        val doc = Jsoup.parse(html, base)

        val title = doc.selectFirst("h1, .info h1, .singleTitle, meta[property=og:title]")?.let {
            if (it.tagName() == "meta") it.attr("content") else it.text()
        }?.trim().orEmpty().ifBlank { "مسلسل" }

        val poster = doc.selectFirst(".poster img, .singlePoster img, .thumb img")?.let { extractImage(it.parent() ?: it) }
            ?: doc.selectFirst("meta[property=og:image]")?.attr("content")?.takeIf { !isBadImage(it) }

        val overview = doc.selectFirst(".story, .description, .synopsis, .singleStory, .entry-content p")?.text()?.trim()

        val backdrop = extractBgUrl(doc.selectFirst(".backdrop_big")?.attr("style"))?.takeIf { !isBadImage(it) }
            ?: extractBgUrl(doc.selectFirst(".backdrop_small")?.attr("style"))?.takeIf { !isBadImage(it) }
            ?: poster
        val posterFinal = poster ?: extractBgUrl(doc.selectFirst(".backdrop_small")?.attr("style"))

        val seriesItem = CatalogItem(
            id = url,
            title = title,
            poster = abs(posterFinal),
            backdrop = abs(backdrop),
            overview = overview,
        )

        val seen = LinkedHashSet<String>()
        val epLinks = doc.select("a.ep-num[href], .episodes-list a[href], .epsList a[href], a[href*='/watch/episodes/']")
            .ifEmpty { doc.select("a[href*='episode']") }
        val episodes = mutableListOf<CatalogItem>()

        for (a in epLinks) {
            val epUrl = normalizeEpisodeUrl(a.attr("href")) ?: continue
            if (epUrl.contains("#") || epUrl.contains("?") || epUrl.contains("wp-json") ||
                epUrl.contains("oembed") || epUrl.endsWith("/see/") || !seen.add(epUrl)) continue
            val epNum = a.attr("data-ep-num").toIntOrNull()
                ?: extractEpisodeNumber(a.attr("title"), epUrl)
                ?: extractEpisodeNumber(a.text(), epUrl)
            val epTitle = (if (epNum != null) "الحلقة $epNum" else null)
                ?: a.attr("title").trim().ifBlank { a.text().trim() }.ifBlank { "حلقة" }
            episodes.add(
                CatalogItem(
                    id = epUrl,
                    title = epTitle,
                    poster = abs(posterFinal),
                    backdrop = abs(backdrop),
                    series_id = url,
                    season = 1,
                    episode_number = epNum,
                )
            )
        }

        // إذا كانت الصفحة نفسها صفحة حلقة مباشرة
        if (episodes.isEmpty()) {
            episodes.add(
                CatalogItem(
                    id = url,
                    title = title,
                    poster = abs(poster),
                    backdrop = abs(poster),
                    series_id = url,
                    season = 1,
                    episode_number = extractEpisodeNumber(title, url) ?: 1,
                )
            )
        }

        return SeriesDetails(seriesItem, episodes)
    }

    /** رابط حلقة نظيف: مطلق، بلا /see/، وبشرطة أخيرة كما يستخدمه الموقع. */
    private fun normalizeEpisodeUrl(raw: String?): String? {
        var u = abs(raw?.trim()?.replace("&amp;", "&")) ?: return null
        if (u.contains("?") || u.contains("#")) return u
        u = u.trimEnd('/')
        if (u.endsWith("/see")) u = u.removeSuffix("/see")
        return "$u/"
    }

    // ───────────────────────── Stream chain ─────────────────────────

    private data class Cached<T>(val value: T, val at: Long)

    private val streamCache = ConcurrentHashMap<String, Cached<EpisodeStream>>()
    private val embedCache = ConcurrentHashMap<String, Cached<StreamServer>>()

    private fun <T> ConcurrentHashMap<String, Cached<T>>.fresh(key: String): T? {
        val c = this[key] ?: return null
        if (System.currentTimeMillis() - c.at > CACHE_MS) { remove(key); return null }
        return c.value
    }

    /** Diagnostics carried into playback_error so a failure says where it stopped. */
    private class Diag(
        var finalUrl: String? = null,
        var title: String? = null,
        var postId: String? = null,
        val steps: MutableList<String> = mutableListOf(),
    )

    private fun Diag.text(): String = buildString {
        append("activeDomain=").append(base)
        append(" finalUrl=").append(finalUrl ?: "-")
        append(" title=").append(title?.take(90) ?: "-")
        append(" postId=").append(postId ?: "-")
        if (steps.isNotEmpty()) append(" steps=").append(steps.joinToString(">"))
    }

    private fun titleOf(html: String): String? =
        Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()?.ifBlank { null }

    private fun hasServers(doc: Document): Boolean =
        doc.select("li.server_nth, .server_nth, #iframe_player").isNotEmpty()

    private fun epPath(url: String?): String? = url?.let {
        runCatching {
            Uri.parse(it).encodedPath?.trimEnd('/')?.removeSuffix("/see")?.ifBlank { "/" }
        }.getOrNull()
    }

    private fun extractPostId(doc: Document, html: String): String? {
        fun digits(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        return Regex("""postid-(\d+)""").find(doc.body()?.className().orEmpty())?.groupValues?.get(1)
            ?: Regex("""postid-(\d+)""").find(html)?.groupValues?.get(1)
            ?: digits(doc.selectFirst("[data-post]")?.attr("data-post"))
            ?: digits(doc.selectFirst("input#comment_post_ID[value]")?.attr("value"))
            ?: Regex("""[?&]p=(\d+)""").find(doc.selectFirst("link[rel=shortlink]")?.attr("href").orEmpty())?.groupValues?.get(1)
    }

    /**
     * Layer 1: GET /see/ (Referer = episode) → servers, or submit any gate form.
     * Layer 2: postId from the episode page → embed/{1..3}/{postId}/2/ directly.
     * Layer 3: Rork relay (fallback when this network gets no player).
     * Layer 4: hidden WebView on effectivePageUrl (16s) for JS-only gates; cookies synced back.
     * Then embed → host iframe → playback API / packer / regex → m3u8. Cached 5 minutes.
     */
    fun streams(episodeId: String, referer: String? = null): EpisodeStream {
        val epUrl = normalizeEpisodeUrl(episodeId) ?: return EpisodeStream()
        streamCache.fresh(epUrl)?.let { return it }
        val watchUrl = "${epUrl}see/"
        val diag = Diag()
        val embeds = LinkedHashMap<String, String>()
        var direct: StreamServer? = null
        var lastHttp: Int? = null
        var serversPageUrl = watchUrl

        // ── Layer 1 ──
        val see = try {
            get(watchUrl, epUrl)
        } catch (e: Exception) {
            diag.steps += "see:${e.javaClass.simpleName}"; null
        }

        // Re-anchor subsequent requests and Referer to the final redirected host (e.g. 3isko.com).
        val effectivePageUrl = see?.finalUrl?.takeIf { it.startsWith("http") } ?: watchUrl
        val effectiveOrigin = originOf(effectivePageUrl)?.let { "$it/" } ?: "${base.trimEnd('/')}/"
        var embedReferer = effectivePageUrl

        if (see != null) {
            lastHttp = see.code
            diag.finalUrl = see.finalUrl
            diag.title = titleOf(see.body)
            diag.steps += "see:${see.code}"
            if (see.hops.isNotEmpty()) diag.steps += "redir[${see.hops.joinToString("→")}]"
            diag.steps += pageSummary(see.body)
            if (see.code in 200..299) {
                serversPageUrl = see.finalUrl
                collectEmbeds(Jsoup.parse(see.body, see.finalUrl), see.body, embeds, see.finalUrl)
                if (embeds.isEmpty()) {
                    solveGates(see, effectivePageUrl, diag)?.let { page ->
                        lastHttp = page.code
                        serversPageUrl = page.finalUrl
                        embedReferer = page.finalUrl
                        collectEmbeds(Jsoup.parse(page.body, page.finalUrl), page.body, embeds, page.finalUrl)
                    }
                }
            }
        }
        // ── Layer 2 ──
        if (embeds.isEmpty()) {
            directEmbedsByPostId(epUrl, effectiveOrigin, see, diag, embeds)?.let { ref ->
                embedReferer = ref
                serversPageUrl = ref
            }
        }
        // ── Layer 3: Rork relay (Cloudflare reads the episode when this network gets no player) ──
        if (embeds.isEmpty()) {
            val relayPageUrl = if (see != null && see.code in 200..299 && see.finalUrl.startsWith("http")) {
                val u = see.finalUrl
                if (u.contains("?") || u.contains("#")) u else "${u.trimEnd('/').removeSuffix("/see")}/"
            } else {
                epUrl
            }
            relayServers(relayPageUrl, effectiveOrigin, diag, embeds)
        }
        // ── Layer 4 ──
        if (embeds.isEmpty()) {
            diag.steps += "webview"
            val wvRef = if (see != null && see.code in 200..299) effectiveOrigin else epUrl
            val cap = runHiddenWebView(effectivePageUrl, wvRef, watchMode = true)
            if (cap != null) {
                cap.finalUrl?.let { diag.finalUrl = it }
                cap.media?.let { direct = StreamServer("سيرفر مباشر", it, "HD", mediaHeaders(cap.finalUrl ?: effectivePageUrl)) }
                cap.html?.let { h ->
                    val capUrl = cap.finalUrl ?: effectivePageUrl
                    titleOf(h)?.let { diag.title = it }
                    collectEmbeds(Jsoup.parse(h, capUrl), h, embeds, capUrl)
                    if (embeds.isNotEmpty()) {
                        embedReferer = capUrl
                        serversPageUrl = capUrl
                    }
                }
                diag.steps += "wv:${if (cap.media != null) "media" else if (embeds.isNotEmpty()) "servers" else "none"}@${cap.finalUrl?.let { Uri.parse(it).host } ?: "-"}${cap.note?.let { "($it)" } ?: ""}"
            } else diag.steps += "wv:timeout"
        }
        if (embeds.isEmpty() && direct == null) {
            Reporter.playbackError(
                "watchUrl", lastHttp, diag.finalUrl ?: effectivePageUrl,
                "no servers found (form/gate/postId/webview) | ${diag.text()}",
                episodeUrl = epUrl,
            )
            return EpisodeStream(episode_number = extractEpisodeNumber("", epUrl), season = 1)
        }

        val servers = mutableListOf<StreamServer>()
        direct?.let { servers.add(it) }
        val entries = embeds.entries.toList()
        var firstIdx = -1
        var lastFailure: StageFailure? = null
        if (servers.isEmpty()) {
            for ((i, e) in entries.withIndex()) {
                try {
                    servers.add(resolveEmbed(e.key, e.value, embedReferer))
                    firstIdx = i
                    break
                } catch (f: StageFailure) {
                    lastFailure = f
                } catch (ex: Exception) {
                    lastFailure = StageFailure("embedUrl", null, e.value, ex.javaClass.simpleName)
                }
            }
        }
        if (servers.isNotEmpty()) {
            entries.drop(firstIdx + 1).forEach { e ->
                servers.add(StreamServer(e.key, e.value, "HD", mapOf(PENDING_HEADER to embedReferer)))
            }
        } else {
            val f = lastFailure ?: StageFailure("embedUrl", null, null, "no embeds resolved")
            Reporter.playbackError(
                f.stage, f.httpCode, f.url,
                "${f.message} (servers=${entries.size}, page=$serversPageUrl) | ${diag.text()}",
                epUrl, entries.firstOrNull()?.key,
            )
        }

        val result = EpisodeStream(
            servers = servers,
            series_id = null,
            season = 1,
            episode_number = extractEpisodeNumber("", epUrl),
        )
        if (servers.isNotEmpty()) streamCache[epUrl] = Cached(result, System.currentTimeMillis())
        return result
    }

    /** Forms that are never a gate: search, login, comments, or template-cloned forms. */
    private fun findGateForm(doc: Document): Element? = doc.select("form").firstOrNull { f ->
        fun excluded(e: Element) =
            e.hasClass("search-form") ||
                e.hasClass("search-sheet__field") ||
                e.hasClass("comment-compose") ||
                e.hasClass("reply-form") ||
                e.id() == "theme3sk_login_user" ||
                e.id() == "theme3sk-comment-form" ||
                e.id() == "commentform"
        !excluded(f) &&
            f.parents().none { excluded(it) || it.tagName().equals("template", ignoreCase = true) } &&
            !f.attr("action").contains("admin-ajax.php", ignoreCase = true) &&
            f.selectFirst("input[name=s], input[type=search], input[type=password], textarea[name=comment]") == null &&
            f.select("input[name]").isNotEmpty()
    }

    /** Submits gate forms (all inputs, hidden included) and JS gates (myUrl/news) until servers appear. */
    private fun solveGates(start: HttpResult, watchUrl: String, diag: Diag): HttpResult? {
        var page = start
        for (step in 0 until 4) {
            if (hasServers(Jsoup.parse(page.body))) return page
            val doc = Jsoup.parse(page.body, page.finalUrl)
            val next: HttpResult = try {
                val myUrl = Regex("""var\s+myUrl\s*=\s*["']([^"']+)["']""").find(page.body)?.groupValues?.get(1)
                val news = Regex("""myInput\.value\s*=\s*["']([^"']+)["']""").find(page.body)?.groupValues?.get(1)
                if (!myUrl.isNullOrBlank() && !news.isNullOrBlank()) {
                    val dUrl = Regex("""var\s+mydUrl\s*=\s*["']([^"']*)["']""").find(page.body)?.groupValues?.get(1).orEmpty()
                    val target = resolveRelativeUrl(myUrl, page.finalUrl) ?: abs(myUrl) ?: myUrl
                    diag.steps += "gateJs"
                    post(target, mapOf("news" to news, "u" to dUrl, "submit" to "submit"), page.finalUrl)
                } else {
                    val form = findGateForm(doc) ?: run { diag.steps += "noForm${if (step > 0) "@${step + 1}" else ""}"; return null }
                    val rawAction = form.attr("action").ifBlank { page.finalUrl }
                    val action = resolveRelativeUrl(rawAction, page.finalUrl) ?: abs(rawAction) ?: page.finalUrl
                    val fields = LinkedHashMap<String, String>()
                    form.select("input[name], button[name], textarea[name], select[name]").forEach { el ->
                        val type = el.attr("type").lowercase()
                        if ((type == "checkbox" || type == "radio") && !el.hasAttr("checked")) return@forEach
                        fields[el.attr("name")] = when (el.tagName()) {
                            "textarea" -> el.text()
                            "select" -> (el.selectFirst("option[selected]") ?: el.selectFirst("option"))?.attr("value").orEmpty()
                            else -> el.attr("value")
                        }
                    }
                    val ref = if (step == 0) watchUrl else page.finalUrl
                    diag.steps += "form${step + 1}"
                    if (form.attr("method").equals("get", ignoreCase = true)) {
                        val u = action.toHttpUrlOrNull()?.newBuilder()?.apply {
                            fields.forEach { (k, v) -> addQueryParameter(k, v) }
                        }?.build()?.toString() ?: action
                        get(u, ref)
                    } else {
                        post(action, fields, ref)
                    }
                }
            } catch (e: Exception) {
                diag.steps += "gate:${e.javaClass.simpleName}"
                return null
            }
            diag.steps += "${next.code}"
            diag.finalUrl = next.finalUrl
            titleOf(next.body)?.let { diag.title = it }
            if (next.code !in 200..299) return null
            page = next
        }
        return page.takeIf { hasServers(Jsoup.parse(it.body)) }
    }

    /** Layer 2: postId → ${embedBase}embed/{1,2,3}/{postId}/2/ with Referer = page.finalUrl. */
    private fun directEmbedsByPostId(
        epUrl: String,
        effectiveOrigin: String,
        see: HttpResult?,
        diag: Diag,
        out: LinkedHashMap<String, String>,
    ): String? {
        val sameEpPage = see != null && see.code in 200..299 &&
            !epPath(see.finalUrl).isNullOrBlank() &&
            epPath(see.finalUrl).equals(epPath(epUrl), ignoreCase = true)
        val initialPage = if (sameEpPage) see else runCatching { get(epUrl, effectiveOrigin) }.getOrNull()
        diag.steps += if (sameEpPage) "ep:reuse" else "ep:${initialPage?.code ?: 0}"
        if (initialPage == null || initialPage.code !in 200..299) return null

        var page: HttpResult = initialPage
        var pageDoc = Jsoup.parse(page.body, page.finalUrl)
        if (!sameEpPage) {
            collectEmbeds(pageDoc, page.body, out, page.finalUrl)
            if (out.isNotEmpty()) {
                diag.finalUrl = page.finalUrl
                return page.finalUrl
            }
        }

        var postId = extractPostId(pageDoc, page.body)
        if (postId == null && sameEpPage && page.finalUrl.trimEnd('/').endsWith("/see", ignoreCase = true)) {
            val epFetch = runCatching { get(epUrl, effectiveOrigin) }.getOrNull()
            diag.steps += "ep:${epFetch?.code ?: 0}"
            if (epFetch != null && epFetch.code in 200..299) {
                page = epFetch
                pageDoc = Jsoup.parse(epFetch.body, epFetch.finalUrl)
                collectEmbeds(pageDoc, epFetch.body, out, epFetch.finalUrl)
                if (out.isNotEmpty()) {
                    diag.finalUrl = epFetch.finalUrl
                    return epFetch.finalUrl
                }
                postId = extractPostId(pageDoc, epFetch.body)
            }
        }

        diag.finalUrl = page.finalUrl
        diag.postId = postId
        if (diag.title == null) diag.title = titleOf(page.body)
        if (postId == null) { diag.steps += "postId:none"; return null }

        val embedBase = embedBaseFrom(page.body, page.finalUrl)
        val embedReferer = page.finalUrl
        var added = 0
        for (n in 1..3) {
            val url = "${embedBase}embed/$n/$postId/2/"
            val r = runCatching { get(url, embedReferer) }.getOrNull()
            if (r == null || r.code !in 200..299) { diag.steps += "embed$n:${r?.code ?: 0}"; continue }
            val d = Jsoup.parse(r.body, r.finalUrl)
            val hasHost = d.select("iframe").any { f ->
                listOf(f.attr("src"), f.attr("data-src"))
                    .firstOrNull { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) } != null
            }
            val ifr = d.select("iframe").size
            val hasErrorMsg = d.selectFirst(".error_msg") != null
            val isHotlinkErr = hasErrorMsg && !hasHost
            diag.steps += "embed$n:${r.code}/${r.body.length}c/if$ifr${if (hasErrorMsg) "E" else ""}${if (hasHost) "+" else ""}"
            if (!isHotlinkErr && (hasHost || findMediaUrlInHtml(r.body) != null)) {
                out[uniqueName(out, "سيرفر $n")] = url
                added++
            }
        }
        return if (added > 0) embedReferer else null
    }

    /** Short page fingerprint for the report: size, real forms, server markers, gate form. */
    private fun pageSummary(html: String): String {
        val withoutTemplates = html.replace(Regex("(?is)<template\\b.*?</template>"), "")
        val forms = Regex("""<form\b""", RegexOption.IGNORE_CASE).findAll(withoutTemplates).count()
        val gate = Regex("""<form[^>]+action=["'][^"']+\.php""", RegexOption.IGNORE_CASE)
            .findAll(withoutTemplates)
            .any { !it.value.contains("admin-ajax.php", ignoreCase = true) }
        val srv = Regex("""server_nth|iframe_player""", RegexOption.IGNORE_CASE).containsMatchIn(html)
        val btn = html.contains("single-watch-btn")
        val cf = html.contains("cf-chl") || html.contains("Just a moment")
        return "pg[${html.length}b,f$forms${if (srv) ",srv" else ",noSrv"}${if (gate) ",gate" else ""}${if (btn) ",btn" else ""}${if (cf) ",cf" else ""}]"
    }

    /** Layer 3: asks the Rork relay for the host iframes (ukrcdn…) of this episode. */
    private fun relayServers(pageUrl: String, siteBase: String, diag: Diag, out: LinkedHashMap<String, String>) {
        val url = Api.RELAY.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("url", pageUrl)
            ?.addQueryParameter("base", siteBase)
            ?.build() ?: return
        val req = Request.Builder().url(url).header("User-Agent", Api.USER_AGENT).header("Accept", "application/json").build()
        val body = try {
            relayHttp.newCall(req).execute().use { r ->
                if (!r.isSuccessful) { diag.steps += "relay:${r.code}"; return }
                r.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            diag.steps += "relay:${e.javaClass.simpleName}"; return
        }
        val obj = runCatching { Json_format.parseToJsonElement(body).jsonObject }.getOrNull()
        val servers = runCatching { obj?.get("servers")?.jsonArray }.getOrNull()
        var added = 0
        servers?.forEach { s ->
            val o = runCatching { s.jsonObject }.getOrNull() ?: return@forEach
            val host = runCatching { o["host"]?.jsonPrimitive?.content }.getOrNull()
            val name = runCatching { o["name"]?.jsonPrimitive?.content }.getOrNull() ?: "سيرفر ${out.size + 1}"
            if (!host.isNullOrBlank() && host.startsWith("http") && !out.containsValue(host)) {
                out[uniqueName(out, name)] = host
                added++
            }
        }
        if (diag.postId == null) diag.postId = runCatching { obj?.get("postId")?.jsonPrimitive?.content }.getOrNull()
        diag.steps += "relay:$added"
    }

    private val relayHttp: OkHttpClient = http.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    /** يجهّز سيرفراً مؤجّلاً (رابط embed) ويعيد رابط الفيديو الفعلي. */
    fun resolvePending(server: StreamServer): StreamServer? {
        val referer = server.headers[PENDING_HEADER] ?: return server
        return try {
            resolveEmbed(server.name, server.url, referer).copy(name = server.name)
        } catch (f: StageFailure) {
            Reporter.playbackError(f.stage, f.httpCode, f.url, f.message.orEmpty(), referer.removeSuffix("see/"), server.name)
            null
        } catch (e: Exception) {
            Reporter.playbackError("embedUrl", null, server.url, e.javaClass.simpleName, referer.removeSuffix("see/"), server.name)
            null
        }
    }

    /** cl_theme {"embed": "..."} or the origin of the redirected page. */
    private fun embedBaseFrom(html: String, fallbackUrl: String = base): String =
        Regex(""""embed"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1)
            ?.replace("\\/", "/")?.let { if (it.endsWith("/")) it else "$it/" }
            ?: originOf(fallbackUrl)?.let { "$it/" }
            ?: "${base.trimEnd('/')}/"

    /** .server_nth + cl_theme.embed → /embed/<nume>/<post>/<2 tv | 1 movie>/ */
    private fun collectEmbeds(
        doc: Document,
        html: String,
        out: LinkedHashMap<String, String>,
        fallbackUrl: String = base,
    ) {
        val embedBase = embedBaseFrom(html, fallbackUrl)

        doc.select("li.server_nth, .server_nth, .serversList li").forEachIndexed { idx, el ->
            val name = el.selectFirst(".server_name")?.text()?.trim()?.ifBlank { null }
                ?: el.text().trim().ifBlank { "سيرفر ${idx + 1}" }
            val direct = el.attr("data-embed").ifBlank { el.attr("data-url") }.ifBlank { el.attr("data-src") }
            val url = if (direct.isNotBlank()) {
                resolveRelativeUrl(direct, fallbackUrl) ?: abs(direct)
            } else {
                val nume = el.attr("data-nume").trim()
                val post = el.attr("data-post").trim()
                val type = el.attr("data-type").trim()
                if (nume.isNotBlank() && post.isNotBlank()) {
                    "${embedBase}embed/$nume/$post/${if (type == "tv" || type.isBlank()) "2" else "1"}/"
                } else null
            }
            if (url != null && !out.containsValue(url)) out[uniqueName(out, name)] = url
        }
        if (out.isEmpty()) {
            doc.select("#iframe_player, .frame-container iframe").forEach { f ->
                val rawSrc = listOf(f.attr("data-serv"), f.attr("src"), f.attr("data-src"))
                    .firstOrNull { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) }
                    .orEmpty()
                val src = if (rawSrc.isNotBlank()) resolveRelativeUrl(rawSrc, fallbackUrl) ?: abs(rawSrc) else null
                if (src != null && src.startsWith("http") && !out.containsValue(src)) {
                    out[uniqueName(out, "سيرفر ${out.size + 1}")] = src
                }
            }
        }
    }

    private fun uniqueName(map: Map<String, String>, name: String): String {
        if (!map.containsKey(name)) return name
        var i = 2
        while (map.containsKey("$name $i")) i++
        return "$name $i"
    }

    /** embed الموقع → iframe المستضيف → رابط m3u8/mp4. Throws StageFailure. */
    private fun resolveEmbed(name: String, embedUrl: String, watchUrl: String): StreamServer {
        embedCache.fresh(embedUrl)?.let { return it.copy(name = name) }
        if (isDirectMedia(embedUrl)) return StreamServer(name, embedUrl, "HD", mediaHeaders(embedUrl))
        // A host iframe (e.g. ukrcdn from the relay) is resolved directly, with the redirected site as Referer.
        Uri.parse(embedUrl).host?.let { h ->
            val path = Uri.parse(embedUrl).encodedPath.orEmpty()
            val isSiteEmbed = Regex("""^/embed/\d+/\d+/\d+/?$""").matches(path)
            if (!isMirrorHost(h) && !isSiteEmbed) {
                val siteRef = originOf(watchUrl)?.let { "$it/" } ?: "${base.trimEnd('/')}/"
                return cache(embedUrl, resolveHost(name, embedUrl, siteRef))
            }
        }

        val embed = try {
            get(embedUrl, watchUrl)
        } catch (e: Exception) {
            throw StageFailure("embedUrl", null, embedUrl, e.javaClass.simpleName)
        }
        if (embed.code !in 200..299) throw StageFailure("embedUrl", embed.code, embedUrl, "embed http ${embed.code}")
        findMediaUrlInHtml(embed.body)?.let {
            return cache(embedUrl, StreamServer(name, it, "HD", mediaHeaders(embedUrl)))
        }

        val doc = Jsoup.parse(embed.body, embed.finalUrl)
        val iframeElement = (doc.selectFirst(".Video iframe[src], .Video iframe[data-src]")
            ?: doc.select("iframe[src], iframe[data-src]").firstOrNull { f ->
                val src = listOf(f.attr("src"), f.attr("data-src"))
                    .firstOrNull { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) }
                    .orEmpty()
                src.isNotBlank() && !isAdHost(src)
            })
        val iframeRaw = iframeElement?.let { f ->
            listOf(f.attr("src"), f.attr("data-src"))
                .firstOrNull { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) }
        }
        val hostUrl = iframeRaw?.let { resolveRelativeUrl(it, embed.finalUrl) }
            ?: run {
                val reason = if (doc.selectFirst(".error_msg") != null) {
                    "embed error_msg (hotlink/referer); ref=$watchUrl"
                } else {
                    "no host iframe in embed; iframeSrc=${iframeRaw.orEmpty()}"
                }
                throw StageFailure("hostIframe", embed.code, embedUrl, "$reason; html=${debugHtml(embed.body)}")
            }

        val server = resolveHost(name, hostUrl, embed.finalUrl)
        return cache(embedUrl, server)
    }

    private fun cache(key: String, s: StreamServer): StreamServer {
        embedCache[key] = Cached(s, System.currentTimeMillis())
        return s
    }

    private fun embedBaseOf(embedUrl: String): String = originOf(embedUrl)?.let { "$it/" } ?: "$base/"

    /** Host page → regex/packer/API → nested iframe → hidden WebView (10s). */
    private fun resolveHost(
        name: String,
        hostUrl: String,
        embedReferer: String,
        depth: Int = 0,
        visited: MutableSet<String> = linkedSetOf(),
    ): StreamServer {
        if (depth > 4 || !visited.add(hostUrl)) {
            throw StageFailure("streamExtract", null, hostUrl, "iframe depth/loop limit; iframeSrc=$hostUrl")
        }
        val host = try {
            get(hostUrl, embedReferer)
        } catch (e: Exception) {
            throw StageFailure("hostIframe", null, hostUrl, e.javaClass.simpleName)
        }
        if (host.code in 200..299) {
            val html = host.body
            findMediaUrlInHtml(html)?.let { return StreamServer(name, it, "HD", mediaHeaders(hostUrl)) }
            unpackAll(html).firstNotNullOfOrNull { findMediaUrlInHtml(it) }?.let {
                return StreamServer(name, it, "HD", mediaHeaders(hostUrl))
            }
            playbackApiUrl(html, host.finalUrl)?.let { api ->
                val media = try {
                    val r = get(api, host.finalUrl, accept = "application/json, text/plain, */*")
                    if (r.code !in 200..299) throw StageFailure("streamExtract", r.code, api, "playback api http ${r.code}")
                    parsePlaybackJson(r.body)
                } catch (f: StageFailure) {
                    throw f
                } catch (e: Exception) {
                    throw StageFailure("streamExtract", null, api, "playback api ${e.javaClass.simpleName}")
                }
                if (media != null) return StreamServer(name, media, "HD", mediaHeaders(hostUrl))
            }

            val doc = Jsoup.parse(html, host.finalUrl)
            val nested = doc.select("iframe[src], iframe[data-src]").firstOrNull { frame ->
                val src = frame.attr("src").ifBlank { frame.attr("data-src") }
                src.isNotBlank() && src != "about:blank" && !isAdHost(src)
            }
            val nestedRaw = nested?.attr("src").ifNullOrBlank { nested?.attr("data-src") }
            val nestedUrl = nestedRaw?.let { resolveRelativeUrl(it, host.finalUrl) }
            if (nestedUrl != null && nestedUrl != host.finalUrl) {
                runCatching { resolveHost(name, nestedUrl, host.finalUrl, depth + 1, visited) }
                    .getOrNull()?.let { return it }
            }
        }
        captureViaHiddenWebView(hostUrl, embedReferer)?.let { return it.copy(name = name) }
        val html = host.body
        val doc = Jsoup.parse(html, host.finalUrl)
        val iframeSrc = doc.select("iframe[src], iframe[data-src]").firstOrNull { frame ->
            val src = frame.attr("src").ifBlank { frame.attr("data-src") }
            src.isNotBlank() && !isAdHost(src)
        }?.let { it.attr("src").ifBlank { it.attr("data-src") } }
            ?.let { resolveRelativeUrl(it, host.finalUrl) }.orEmpty()
        throw StageFailure(
            "streamExtract", host.code, host.finalUrl,
            "no media url on host page; iframeSrc=$iframeSrc; html=${debugHtml(html)}",
        )
    }

    private fun playbackApiUrl(html: String, hostUrl: String): String? {
        val raw = Regex("""fetch\(\s*["']([^"']+)["']""").findAll(html)
            .map { it.groupValues[1].replace("\\/", "/") }
            .firstOrNull { it.contains("/api/") || it.contains("playback") }
            ?: Regex("""\.open\(\s*["'][A-Z]+["']\s*,\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(html).map { it.groupValues[1].replace("\\/", "/") }
                .firstOrNull { it.contains("/api/") || it.contains("playback") }
            ?: Regex("""["']((?:https?:)?[^"'\s]*/api/[^"'\s]*playback[^"'\s]*)["']""").find(html)
                ?.groupValues?.get(1)?.replace("\\/", "/")
            ?: return null
        return resolveRelativeUrl(raw, hostUrl)
    }

    private fun parsePlaybackJson(body: String): String? {
        val obj = runCatching { Json_format.parseToJsonElement(body).jsonObject }.getOrNull()
        if (obj != null) {
            for (k in listOf("url", "file", "src", "hls", "playlist", "stream")) {
                val v = runCatching { obj[k]?.jsonPrimitive?.content }.getOrNull()
                if (!v.isNullOrBlank() && v.startsWith("http")) return v
            }
        }
        return findMediaUrlInHtml(body)
    }

    /** Media requests carry the player page's Referer/Origin and cookies from the extraction session. */
    private fun mediaHeaders(hostUrl: String): Map<String, String> {
        val origin = originOf(hostUrl)
        val headers = linkedMapOf("User-Agent" to Api.USER_AGENT, "Referer" to hostUrl)
        if (origin != null) headers["Origin"] = origin
        hostUrl.toHttpUrlOrNull()?.let { url ->
            MemoryCookieJar.loadForRequest(url).takeIf { it.isNotEmpty() }
                ?.joinToString("; ") { "${it.name}=${it.value}" }
                ?.let { headers["Cookie"] = it }
        }
        return headers
    }

    private fun resolveRelativeUrl(raw: String, baseUrl: String): String? {
        val value = raw.trim().replace("\\/", "/")
        if (value.isEmpty() || value == "about:blank" || value.startsWith("javascript:", true)) return null
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        return base.resolve(value)?.toString()
    }

    private fun debugHtml(html: String): String {
        val normalized = html
            .replace(Regex("(?is)<style\\b.*?</style>"), " ")
            .replace(Regex("(?i)([?&](?:token|key|sig|signature|auth|expires|g)=)[^&\\s\"'<>]+"), "$1[redacted]")
            .replace(Regex("\\s+"), " ")
        val marker = Regex("(?i)(<iframe\\b|fetch\\s*\\(|XMLHttpRequest|eval\\s*\\(|<video\\b|<source\\b|m3u8)")
            .find(normalized)?.range?.first ?: 0
        val start = (marker - 120).coerceAtLeast(0)
        return normalized.substring(start, (start + 600).coerceAtMost(normalized.length))
    }

    private fun String?.ifNullOrBlank(fallback: () -> String?): String? = this?.takeIf { it.isNotBlank() } ?: fallback()

    private fun isDirectMedia(url: String): Boolean {
        val lower = url.lowercase().substringBefore('?')
        if (lower.endsWith(".jpg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".css") || lower.endsWith(".js")) {
            return false
        }
        return lower.contains(".m3u8") || lower.endsWith(".mp4")
    }

    private fun findMediaUrlInHtml(html: String): String? {
        val text = html.replace("\\/", "/")
        val m3u8 = Regex("""https?://[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*""", RegexOption.IGNORE_CASE).find(text)?.value
        if (m3u8 != null) return m3u8
        return Regex("""https?://[^\s"'<>\\]+\.mp4(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE).find(text)?.value
    }

    // ── Dean Edwards P.A.C.K.E.R ──
    private fun unpackAll(html: String): List<String> {
        val re = Regex("""eval\(function\(p,a,c,k,e,[rd]\).*?\}\('(.*?)',\s*(\d+),\s*(\d+),\s*'(.*?)'\.split\('\|'\)""", RegexOption.DOT_MATCHES_ALL)
        return re.findAll(html).mapNotNull { m ->
            runCatching {
                unpack(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3].toInt(), m.groupValues[4].split("|"))
            }.getOrNull()
        }.toList()
    }

    private fun unpack(p: String, a: Int, c: Int, k: List<String>): String {
        fun enc(n: Int): String {
            val chars = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
            if (n == 0) return "0"
            var x = n
            val sb = StringBuilder()
            while (x > 0) { sb.append(chars[x % a]); x /= a }
            return sb.reverse().toString()
        }
        val dict = HashMap<String, String>()
        for (i in c - 1 downTo 0) {
            val key = enc(i)
            dict[key] = k.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: key
        }
        return Regex("""\b\w+\b""").replace(p.replace("\\'", "'")) { dict[it.value] ?: it.value }
    }

    private fun isAdHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return true
        val u = url.lowercase()
        return AD_HOSTS.any { u.contains(it) }
    }

    /** Last resort on the host page only: 10s cap, ads and popups blocked. */
    private fun captureViaHiddenWebView(pageUrl: String, referer: String): StreamServer? {
        val cap = runHiddenWebView(pageUrl, referer, watchMode = false) ?: return null
        val media = cap.media ?: return null
        return StreamServer("سيرفر مباشر", media, "HD", mediaHeaders(pageUrl))
    }

    private data class WebCapture(val media: String?, val html: String?, val finalUrl: String?, val note: String? = null)

    /** Copies OkHttp cookies into the WebView before loading a page. */
    private fun pushCookiesToWebView(url: String) {
        val httpUrl = url.toHttpUrlOrNull() ?: return
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        MemoryCookieJar.loadForRequest(httpUrl).forEach { c -> cm.setCookie(url, c.toString()) }
    }

    /** Copies the WebView's cookies (gate/JS challenges) back into OkHttp. */
    private fun pullCookiesFromWebView(urls: Collection<String?>) {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return
        urls.filterNotNull().distinct().forEach { u ->
            val httpUrl = u.toHttpUrlOrNull() ?: return@forEach
            val header = runCatching { cm.getCookie(u) }.getOrNull() ?: return@forEach
            val cookies = header.split(";").mapNotNull { Cookie.parse(httpUrl, it.trim()) }
            if (cookies.isNotEmpty()) MemoryCookieJar.saveFromResponse(httpUrl, cookies)
        }
    }

    /**
     * Hidden WebView, 10s cap (16s watch mode), ads blocked, no popups. Host mode stays on
     * the host and returns media; watch mode follows gate redirects and returns servers HTML.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun runHiddenWebView(pageUrl: String, referer: String, watchMode: Boolean): WebCapture? {
        val latch = CountDownLatch(1)
        val captured = AtomicReference<String?>(null)
        val capturedHtml = AtomicReference<String?>(null)
        val finalUrl = AtomicReference<String?>(pageUrl)
        val mainHandler = Handler(Looper.getMainLooper())
        var webViewRef: WebView? = null
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        val gateClicks = java.util.concurrent.atomic.AtomicInteger(0)
        val lastSummary = AtomicReference<String?>(null)

        fun deliver(url: String) {
            if (captured.compareAndSet(null, url)) latch.countDown()
        }

        // Watch mode: return the servers page once it appears; exclude comment/login/admin-ajax forms.
        val serversProbe = if (watchMode) {
            "try { if (document.querySelector('li.server_nth,.server_nth,#iframe_player,.Video iframe[src]:not([src=\"\"])')) return 'HTML:' + location.href + '\\n' + document.documentElement.outerHTML; } catch(e){}" +
                "try { var f=document.querySelector('.single_buttons form, form[action*=\".php\"]:not([action*=\"admin-ajax.php\"]):not(#theme3sk-comment-form):not(#theme3sk_login_user)'); var k='samr_gate_'+location.pathname; " +
                "if(f && !sessionStorage.getItem(k)){ sessionStorage.setItem(k,'1'); var b=f.querySelector('button[type=submit],input[type=submit]'); if(b&&b.click) b.click(); else f.submit(); return 'GATE'; } } catch(e){}"
        } else ""
        val probeJs = """
            (function(){
              $serversProbe
              try { var v=document.querySelector('video'); if(v){ var s=v.currentSrc||v.src; if(s&&s.indexOf('blob:')!==0) return s; } } catch(e){}
              try { var h=document.documentElement.innerHTML; var m=h.match(/https?:[^"'\s<>]+\.m3u8[^"'\s<>]*/i); if(m) return m[0].replace(/\\\//g,'/'); } catch(e){}
              try { var b=document.querySelector('.jw-display-icon-container,.vjs-big-play-button,.plyr__control--overlaid'); if(b&&b.click) b.click(); } catch(e){}
              return '';
            })();
        """.trimIndent()

        mainHandler.post {
            try {
                val wv = WebView(context.applicationContext)
                webViewRef = wv
                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    loadsImagesAutomatically = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    userAgentString = Api.USER_AGENT
                }
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        val u = request?.url?.toString().orEmpty()
                        if (AD_HOSTS.any { u.lowercase().contains(it) }) {
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        if (captured.get() == null && isDirectMedia(u)) deliver(u)
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val u = request?.url ?: return true
                        if (request.isForMainFrame != true) return false
                        if (AD_HOSTS.any { u.toString().lowercase().contains(it) }) return true
                        if (u.scheme != "http" && u.scheme != "https") return true
                        // watch mode follows gate redirects; host mode stays on the host
                        return !watchMode && u.host != Uri.parse(pageUrl).host
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (!url.isNullOrBlank()) finalUrl.set(url)
                    }
                }
                runCatching { pushCookiesToWebView(pageUrl) }
                wv.loadUrl(pageUrl, mapOf("Referer" to referer))
                val poll = object : Runnable {
                    override fun run() {
                        if (done.get() || captured.get() != null || capturedHtml.get() != null) return
                        webViewRef?.evaluateJavascript(probeJs) { raw ->
                            val v = runCatching {
                                Json_format.parseToJsonElement(raw ?: "").jsonPrimitive.content
                            }.getOrNull().orEmpty()
                            when {
                                v.startsWith("HTML:") -> {
                                    val body = v.removePrefix("HTML:")
                                    finalUrl.set(body.substringBefore('\n'))
                                    if (capturedHtml.compareAndSet(null, body.substringAfter('\n'))) latch.countDown()
                                }
                                v == "GATE" -> gateClicks.incrementAndGet()
                                v.startsWith("http") -> deliver(v.replace("\\/", "/"))
                            }
                        }
                        mainHandler.postDelayed(this, 1000)
                    }
                }
                mainHandler.postDelayed(poll, 1200)
            } catch (_: Exception) {
                latch.countDown()
            }
        }

        latch.await(if (watchMode) 16L else 10L, TimeUnit.SECONDS)
        if (watchMode && captured.get() == null && capturedHtml.get() == null) {
            // Timed out: note where the WebView ended and what the page held, for the report.
            val probed = CountDownLatch(1)
            mainHandler.post {
                runCatching {
                    webViewRef?.evaluateJavascript(
                        "(function(){try{return location.host+'|'+document.title.slice(0,40)+'|f'+document.forms.length+'|if'+document.querySelectorAll('iframe').length+'|srv'+(document.querySelector('.server_nth,#iframe_player')?1:0)}catch(e){return ''}})();"
                    ) { raw ->
                        lastSummary.set(runCatching { Json_format.parseToJsonElement(raw ?: "").jsonPrimitive.content }.getOrNull())
                        probed.countDown()
                    } ?: probed.countDown()
                }.onFailure { probed.countDown() }
            }
            probed.await(1500, TimeUnit.MILLISECONDS)
        }
        done.set(true)
        pullCookiesFromWebView(listOf(pageUrl, finalUrl.get(), originOf(pageUrl)?.let { "$it/" }, "$base/"))
        mainHandler.post { runCatching { webViewRef?.stopLoading(); webViewRef?.destroy() } }
        val media = captured.get()
        val html = capturedHtml.get()
        if (media == null && html == null) {
            if (!watchMode) return null
            return WebCapture(null, null, finalUrl.get(), "timeout,gate${gateClicks.get()},${lastSummary.get().orEmpty()}")
        }
        return WebCapture(media, html, finalUrl.get())
    }

    private companion object {
        const val CACHE_MS = 5 * 60 * 1000L

        /** Old قصة عشق mirrors whose content links move to the active domain. */
        val MIRROR_MARKERS = listOf("3ick", "3isk", "3esk", "3iisk", "3sk.", "esheeq", "qesat", "qissat")

        /** Only site pages and uploads are moved; gate .php and /embed/ links are not. */
        val CONTENT_PATH = Regex("""^/(watch|series|serie|w-srs|w-hlqat|episodes?|tvshows|season|search|wp-content|page|category|genre)(/|$)""", RegexOption.IGNORE_CASE)
        const val HTML_ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8"
        val AD_HOSTS = listOf(
            "doubleclick", "googlesyndication", "googletagmanager", "google-analytics", "adsterra",
            "popads", "popcash", "propellerads", "exoclick", "juicyads", "onclick", "hilltopads",
            "a-ads", "adcash", "monetag", "profitableratecpm", "histats", "yandex.ru/metrika",
        )
    }
}

@Serializable
data class HomeData(
    val hero: CatalogItem? = null,
    val continueWatching: List<CatalogItem> = emptyList(),
    val latestEpisodes: List<CatalogItem> = emptyList(),
    val latestSeries: List<CatalogItem> = emptyList(),
)

/** علامة داخلية لسيرفر لم يُجهَّز بعد؛ قيمتها هي الـ Referer. */
const val PENDING_HEADER = "X-Samr-Pending"

data class SeriesDetails(val series: CatalogItem, val episodes: List<CatalogItem>)
