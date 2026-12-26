/**
 * SAMR TV relay: when a TV's network gets the site's pages without a player
 * (no watch form, empty embeds), the app asks this Worker to read the episode
 * from Cloudflare's network and return the host iframe links (ukrcdn…).
 * Only قصة عشق mirror hosts are accepted, so it is not an open proxy.
 */
const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Allow-Headers": "Authorization, Content-Type",
};

const UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const HTML_ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8";
const MIRROR_MARKERS = ["3ick", "3isk", "3esk", "3iisk", "3sk.", "esheeq", "qesat", "qissat"];

function json(body: unknown, status = 200): Response {
  return Response.json(body, { status, headers: { ...CORS_HEADERS, "Cache-Control": "no-store" } });
}

function isMirror(host: string): boolean {
  const h = host.toLowerCase();
  return MIRROR_MARKERS.some((m) => h.includes(m));
}

function parseSiteUrl(raw: string | null): URL | null {
  if (!raw) return null;
  try {
    const u = new URL(raw);
    if (u.protocol !== "https:" && u.protocol !== "http:") return null;
    if (!isMirror(u.hostname)) return null;
    return u;
  } catch {
    return null;
  }
}

async function fetchHtml(url: string, referer: string): Promise<{ code: number; body: string; finalUrl: string }> {
  const r = await fetch(url, {
    headers: { "User-Agent": UA, Accept: HTML_ACCEPT, "Accept-Language": "ar,en-US;q=0.9,en;q=0.8", Referer: referer },
    redirect: "follow",
    signal: AbortSignal.timeout(9000),
  });
  return { code: r.status, body: await r.text(), finalUrl: r.url || url };
}

function postIdOf(html: string): string | null {
  return (
    html.match(/postid-(\d+)/)?.[1] ??
    html.match(/data-post=["'](\d+)["']/)?.[1] ??
    html.match(/id=["']comment_post_ID["'][^>]*value=["'](\d+)["']/)?.[1] ??
    html.match(/[?&]p=(\d+)/)?.[1] ??
    null
  );
}

function embedBaseOf(html: string, fallbackOrigin: string): string {
  const m = html.match(/"embed"\s*:\s*"([^"]+)"/)?.[1]?.replace(/\\\//g, "/");
  const b = m && /^https?:\/\//.test(m) ? m : `${fallbackOrigin}/`;
  return b.endsWith("/") ? b : `${b}/`;
}

function titleOf(html: string): string | null {
  return html.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1]?.replace(/\s+/g, " ").trim() || null;
}

function iframeSrcOf(html: string): string | null {
  for (const m of html.matchAll(/<iframe\b[^>]*?\s(?:data-src|src)=["']([^"']+)["']/gi)) {
    const src = m[1].trim();
    if (!src || src === "about:blank") continue;
    return src.startsWith("//") ? `https:${src}` : src;
  }
  const media = html.replace(/\\\//g, "/").match(/https?:\/\/[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*/i)?.[0];
  return media ?? null;
}

async function resolveEpisode(epInput: URL, active: URL | null) {
  const steps: string[] = [];
  let path = epInput.pathname.replace(/\/+$/, "");
  if (path.endsWith("/see")) path = path.slice(0, -4);
  path = `${path}/`;
  const hosts = [active?.origin, epInput.origin].filter((v, i, a): v is string => !!v && a.indexOf(v) === i);

  for (const origin of hosts) {
    const epUrl = `${origin}${path}`;
    let page;
    try {
      page = await fetchHtml(epUrl, `${origin}/`);
    } catch (e) {
      steps.push(`${new URL(origin).hostname}:ep:${(e as Error).name}`);
      continue;
    }
    steps.push(`${new URL(origin).hostname}:ep:${page.code}`);
    if (page.code < 200 || page.code > 299) continue;
    const postId = postIdOf(page.body);
    if (!postId) {
      steps.push("postId:none");
      continue;
    }
    const finalOrigin = new URL(page.finalUrl).origin;
    const embedBase = embedBaseOf(page.body, finalOrigin);
    const watchUrl = `${finalOrigin}${path}see/`;
    const servers: { name: string; embed: string; host: string }[] = [];
    const results = await Promise.all(
      [1, 2, 3].map(async (n) => {
        const embed = `${embedBase}embed/${n}/${postId}/2/`;
        try {
          const r = await fetchHtml(embed, watchUrl);
          const host = r.code >= 200 && r.code <= 299 ? iframeSrcOf(r.body) : null;
          return { n, embed, code: r.code, host };
        } catch (e) {
          return { n, embed, code: 0, host: null as string | null, err: (e as Error).name };
        }
      }),
    );
    for (const r of results) {
      steps.push(`embed${r.n}:${r.code}${r.host ? "+" : ""}`);
      if (r.host) servers.push({ name: `سيرفر ${r.n}`, embed: r.embed, host: r.host });
    }
    if (servers.length) {
      return { ok: true, postId, title: titleOf(page.body), finalUrl: page.finalUrl, embedReferer: embedBase, servers, steps };
    }
  }
  return { ok: false, servers: [], steps };
}

export default {
  async fetch(request: Request): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }
    const url = new URL(request.url);
    if (url.pathname === "/ping") {
      return json({ ok: true, now: new Date().toISOString() });
    }
    if (url.pathname === "/resolve" && request.method === "GET") {
      const ep = parseSiteUrl(url.searchParams.get("url"));
      if (!ep) return json({ ok: false, error: "bad_url" }, 400);
      const active = parseSiteUrl(url.searchParams.get("base"));
      try {
        return json(await resolveEpisode(ep, active));
      } catch (e) {
        return json({ ok: false, error: (e as Error).message ?? "error", servers: [] }, 502);
      }
    }
    return json({ error: "not_found" }, 404);
  },
} satisfies ExportedHandler;
