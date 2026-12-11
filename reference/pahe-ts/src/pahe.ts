import { HttpError, ParseError } from "./errors.ts";
import { findTags, parseAttrs, textOf } from "./html.ts";
import { Http, type HttpOptions } from "./http.ts";
import { downloadHls, type HlsDownloadOptions } from "./hls.ts";
import { downloadFile, resolveDownload, resolveStream } from "./kwik.ts";
import type {
  AiringItem,
  AnimeInfo,
  AnimeSummary,
  DownloadLink,
  Episode,
  EpisodeLink,
  Page,
  PlayPage,
  ResolvedStream,
  StreamSource,
} from "./types.ts";

export interface AnimePaheOptions extends HttpOptions {
  /** The site lists animepahe.pw / .com / .org as its domains. Default `https://animepahe.pw`. */
  baseUrl?: string;
}

export type EpisodeSort = "episode_desc" | "episode_asc";

// ---- raw API shapes (snake_case, as the site returns them) -----------------

interface RawPage<T> {
  total: number;
  per_page: number;
  current_page: number;
  last_page: number;
  data: T[];
}

interface RawAnime {
  id: number;
  session: string;
  title: string;
  type: string;
  episodes: number;
  status: string;
  season: string;
  year: number;
  score: number | null;
  poster: string;
}

interface RawEpisode {
  id: number;
  anime_id: number;
  session: string;
  episode: number;
  episode2: number;
  edition: string;
  title: string;
  snapshot: string;
  disc: string;
  audio: string;
  duration: string;
  filler: number;
  created_at: string;
}

interface RawAiring {
  id: number;
  anime_id: number;
  anime_title: string;
  anime_session: string;
  session: string;
  episode: number;
  episode2: number;
  edition: string;
  fansub: string;
  snapshot: string;
  disc: string;
  filler: number;
  completed: number;
  created_at: string;
}

function mapPage<R, T>(raw: RawPage<R>, map: (r: R) => T): Page<T> {
  if (!raw || !Array.isArray(raw.data)) throw new ParseError("API response has no data[]");
  return {
    total: raw.total ?? 0,
    perPage: raw.per_page ?? raw.data.length,
    currentPage: raw.current_page ?? 1,
    lastPage: raw.last_page ?? 1,
    data: raw.data.map(map),
  };
}

const mapAnime = (a: RawAnime): AnimeSummary => ({
  id: a.id,
  session: a.session,
  title: a.title,
  type: a.type,
  episodes: a.episodes,
  status: a.status,
  season: a.season,
  year: a.year,
  score: a.score ?? null,
  poster: a.poster,
});

const mapEpisode = (e: RawEpisode): Episode => ({
  id: e.id,
  animeId: e.anime_id,
  session: e.session,
  episode: e.episode,
  episode2: e.episode2,
  edition: e.edition,
  title: e.title,
  snapshot: e.snapshot,
  disc: e.disc,
  audio: e.audio,
  duration: e.duration,
  filler: e.filler === 1,
  createdAt: e.created_at,
});

const mapAiring = (a: RawAiring): AiringItem => ({
  id: a.id,
  animeId: a.anime_id,
  animeTitle: a.anime_title,
  animeSession: a.anime_session,
  session: a.session,
  episode: a.episode,
  episode2: a.episode2,
  edition: a.edition,
  fansub: a.fansub,
  snapshot: a.snapshot,
  disc: a.disc,
  filler: a.filler === 1,
  completed: a.completed === 1,
  createdAt: a.created_at,
});

/** The site serves thumbnails by inserting `.th` before the extension of poster URLs. */
export const posterThumb = (poster: string): string => poster.replace(/\.webp$/, ".th.webp");

// ---- HTML parsers -----------------------------------------------------------

export function parsePlayPage(html: string, animeSession: string, episodeSession: string): PlayPage {
  const sources: StreamSource[] = [];
  for (const m of html.matchAll(/<button\b[^>]*\bdata-src\s*=[^>]*>/gi)) {
    const a = parseAttrs(m[0]);
    const embedUrl = a["data-src"] ?? a["data-url"];
    if (!embedUrl || !/\/e\//.test(embedUrl)) continue;
    sources.push({
      embedUrl,
      fansub: a["data-fansub"] ?? "",
      resolution: Number(a["data-resolution"]) || 0,
      audio: a["data-audio"] ?? "",
      av1: a["data-av1"] === "1",
      active: /\bactive\b/.test(a["class"] ?? ""),
    });
  }

  const downloads: DownloadLink[] = [];
  for (const m of html.matchAll(/<a\b([^>]*\bhref\s*=\s*"(https?:\/\/pahe\.win\/[^"]+)"[^>]*)>([\s\S]*?)<\/a>/gi)) {
    const label = textOf(m[3]!);
    // "HorribleSubs · 720p (116MB)" — fansub, resolution, optional size, optional extra badges.
    const parts = /^(.*?)\s*·\s*(\d{3,4})p\s*(?:\(([\d.]+\s*[KMGT]?B)\))?/i.exec(label);
    downloads.push({
      url: m[2]!,
      fansub: parts?.[1]?.trim() ?? "",
      resolution: Number(parts?.[2]) || 0,
      sizeLabel: parts?.[3]?.replace(/\s+/g, "") ?? null,
      label,
    });
  }

  // The episode dropdown lists every episode: <div id="scrollArea"> <a href="/play/<anime>/<hex>">Episode N </a>...
  const episodes: EpisodeLink[] = [];
  const areaStart = html.indexOf('id="scrollArea"');
  if (areaStart >= 0) {
    const area = html.slice(areaStart, html.indexOf("</div>", areaStart));
    for (const m of area.matchAll(/<a\b[^>]*\bhref\s*=\s*"\/play\/[\w-]+\/([0-9a-f]{64})"[^>]*>([\s\S]*?)<\/a>/gi)) {
      episodes.push({ session: m[1]!, label: textOf(m[2]!) });
    }
  }

  const title = /<title>\s*([^<]*?)\s*(?:::[^<]*)?<\/title>/i.exec(html)?.[1] ?? null;
  const defaultEmbedUrl = /\blet\s+url\s*=\s*"(https?:\/\/[^"]+\/e\/[^"]+)"/.exec(html)?.[1] ?? null;

  if (sources.length === 0 && downloads.length === 0) {
    throw new ParseError("play page: no stream sources or download links found");
  }
  return { animeSession, episodeSession, title, defaultEmbedUrl, sources, downloads, episodes };
}

export function parseAnimeInfo(html: string, session: string): AnimeInfo {
  const meta: Record<string, string> = {};
  for (const a of findTags(html, "meta")) {
    const key = a["name"] ?? a["property"];
    if (key && a["content"] !== undefined) meta[key] = a["content"];
  }
  const num = (k: string) => (meta[k] !== undefined && meta[k] !== "" ? Number(meta[k]) : null);
  return {
    session,
    id: num("id"),
    title: meta["og:title"] ?? null,
    description: meta["og:description"] ?? meta["description"] ?? null,
    poster: meta["og:image"] ?? null,
    external: {
      mal: num("mal"),
      anilist: num("anilist"),
      anidb: num("anidb"),
      kitsu: num("kitsu"),
      ann: num("ann"),
      animePlanet: meta["anime_planet"] ?? null,
    },
  };
}

// ---- client -----------------------------------------------------------------

export class AnimePahe {
  readonly baseUrl: string;
  readonly http: Http;

  constructor(opts: AnimePaheOptions = {}) {
    this.baseUrl = (opts.baseUrl ?? "https://animepahe.pw").replace(/\/+$/, "");
    this.http = new Http(opts);
  }

  #api<T>(params: Record<string, string | number>): Promise<T> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) qs.set(k, String(v));
    return this.http.json<T>(`${this.baseUrl}/api?${qs}`, {
      referer: `${this.baseUrl}/`,
      headers: { accept: "application/json, text/javascript, */*; q=0.01", "x-requested-with": "XMLHttpRequest" },
    });
  }

  /** `GET /api?m=search&q=` — the site caps `total` at 1000. */
  async search(query: string): Promise<Page<AnimeSummary>> {
    return mapPage(await this.#api<RawPage<RawAnime>>({ m: "search", q: query }), mapAnime);
  }

  /** `GET /api?m=airing&page=` — newest releases across the site, 12 per page. */
  async airing(page = 1): Promise<Page<AiringItem>> {
    return mapPage(await this.#api<RawPage<RawAiring>>({ m: "airing", page }), mapAiring);
  }

  /** `GET /api?m=release&id=<anime session>&sort=&page=` — 30 episodes per page. */
  async episodes(animeSession: string, opts: { page?: number; sort?: EpisodeSort } = {}): Promise<Page<Episode>> {
    const raw = await this.#api<RawPage<RawEpisode>>({
      m: "release",
      id: animeSession,
      sort: opts.sort ?? "episode_desc",
      page: opts.page ?? 1,
    });
    return mapPage(raw, mapEpisode);
  }

  /** Walk every page of an anime's episodes. */
  async *allEpisodes(animeSession: string, sort: EpisodeSort = "episode_asc"): AsyncGenerator<Episode> {
    for (let page = 1; ; page++) {
      const res = await this.episodes(animeSession, { page, sort });
      yield* res.data;
      if (page >= res.lastPage) return;
    }
  }

  /** Scrape `/anime/<session>` <meta> tags for ids and description. */
  async animeInfo(animeSession: string): Promise<AnimeInfo> {
    const html = await this.http.text(`${this.baseUrl}/anime/${animeSession}`, { referer: `${this.baseUrl}/` });
    return parseAnimeInfo(html, animeSession);
  }

  /** Scrape `/play/<anime>/<episode>` for stream embeds and download short-links. */
  async playPage(animeSession: string, episodeSession: string): Promise<PlayPage> {
    const html = await this.http.text(`${this.baseUrl}/play/${animeSession}/${episodeSession}`, {
      referer: `${this.baseUrl}/anime/${animeSession}`,
    });
    return parsePlayPage(html, animeSession, episodeSession);
  }

  /**
   * Resolve a `pahe.win/<id>` short-link to the kwik `/f/<id>` page URL.
   * UNVERIFIED: the hop was not followed during research. Handles both a plain redirect and
   * an interstitial HTML page that links to kwik.
   */
  async resolveShortLink(shortUrl: string): Promise<string> {
    const res = await this.http.request(shortUrl, { redirect: "manual", referer: `${this.baseUrl}/` });
    const location = res.headers.get("location");
    if (location && /kwik\.[a-z]+\/f\//.test(location)) return new URL(location, shortUrl).href;
    const html = await res.text();
    const hit = /https?:\/\/kwik\.[a-z]+\/f\/[\w-]+/i.exec(html)?.[0];
    if (hit) return hit;
    if (!res.ok && !location) throw new HttpError(shortUrl, res.status);
    throw new ParseError(`pahe.win link did not lead to a kwik /f/ page: ${shortUrl}`);
  }

  /** Run the kwik download handshake and return the file URL (does not download). */
  resolveDownload(kwikFileUrl: string) {
    return resolveDownload(this.http, kwikFileUrl);
  }

  /** Stream a resolved file URL to disk. */
  download(fileUrl: string, destPath: string, onProgress?: Parameters<typeof downloadFile>[3]) {
    return downloadFile(this.http, fileUrl, destPath, onProgress);
  }

  /** Resolve a stream source's kwik embed to its HLS playlist URL and the headers the CDN expects. */
  resolveStream(embedUrl: string, animeSession: string, episodeSession: string) {
    return resolveStream(this.http, embedUrl, `${this.baseUrl}/play/${animeSession}/${episodeSession}`);
  }

  /** Fetch, decrypt (AES-128) and concatenate a resolved stream into one MPEG-TS file. */
  downloadStream(stream: ResolvedStream, destPath: string, opts: Omit<HlsDownloadOptions, "headers"> = {}) {
    return downloadHls(this.http, stream.playlistUrl, destPath, { ...opts, headers: stream.headers });
  }
}
