/** A page of results, normalised from the site's Laravel-style paginator. */
export interface Page<T> {
  total: number;
  perPage: number;
  currentPage: number;
  lastPage: number;
  data: T[];
}

export interface AnimeSummary {
  /** Numeric site id (also `anime_id` elsewhere). */
  id: number;
  /** UUID used in `/anime/<session>` and `/play/<session>/...` URLs. */
  session: string;
  title: string;
  type: string;
  /** 0 means unknown. */
  episodes: number;
  status: string;
  season: string;
  /** 0 means unknown. */
  year: number;
  /** 0-10 scale, null when unrated. */
  score: number | null;
  poster: string;
}

export interface AnimeInfo {
  session: string;
  id: number | null;
  title: string | null;
  description: string | null;
  poster: string | null;
  /** External ids from the page's <meta> tags. */
  external: {
    mal: number | null;
    anilist: number | null;
    anidb: number | null;
    kitsu: number | null;
    ann: number | null;
    animePlanet: string | null;
  };
}

export interface Episode {
  id: number;
  animeId: number;
  /** 64-char hex id used in `/play/<anime>/<session>`. */
  session: string;
  episode: number;
  /** Second episode number for multi-episode releases, 0 if none. */
  episode2: number;
  edition: string;
  title: string;
  snapshot: string;
  disc: string;
  audio: string;
  duration: string;
  filler: boolean;
  createdAt: string;
}

export interface AiringItem {
  id: number;
  animeId: number;
  animeTitle: string;
  animeSession: string;
  /** Episode session (64-char hex). */
  session: string;
  episode: number;
  episode2: number;
  edition: string;
  fansub: string;
  snapshot: string;
  disc: string;
  filler: boolean;
  completed: boolean;
  createdAt: string;
}

export interface StreamSource {
  /** kwik embed URL, `https://kwik.cx/e/<id>`. */
  embedUrl: string;
  fansub: string;
  resolution: number;
  audio: string;
  av1: boolean;
  /** True for the variant the site preselects. */
  active: boolean;
}

export interface DownloadLink {
  /** Short link, `https://pahe.win/<id>`. Redirects to a kwik `/f/` page. */
  url: string;
  fansub: string;
  resolution: number;
  /** Size as the site prints it, e.g. `116MB`. */
  sizeLabel: string | null;
  /** Full label text with tags stripped. */
  label: string;
}

export interface PlayPage {
  animeSession: string;
  episodeSession: string;
  title: string | null;
  /** Embed URL the page loads by default. */
  defaultEmbedUrl: string | null;
  sources: StreamSource[];
  downloads: DownloadLink[];
  /**
   * Every episode of the show, from the page's episode dropdown (`#scrollArea`).
   * One request returns the complete list (1180 entries for One Piece), oldest first.
   */
  episodes: EpisodeLink[];
}

export interface KwikFileInfo {
  /** Absolute URL the download form POSTs to. */
  formAction: string;
  /** CSRF token (`_token`) for that POST. */
  token: string;
  fileName: string | null;
  /** Human size as printed, e.g. `65.45 MB`. */
  size: string | null;
  /** Exact byte count from the page (`<abbr title="68631489 Bytes">`). */
  sizeBytes: number | null;
  mime: string | null;
  resolution: string | null;
  uploaded: string | null;
  crc32: string | null;
  md5: string | null;
  sha1: string | null;
}

export interface ResolvedStream {
  /** HLS media playlist URL extracted from the embed (`.../uwu.m3u8` on an owocdn.top vault). */
  playlistUrl: string;
  /**
   * Headers the browser player sends for the playlist, key and segments:
   * `Origin: https://kwik.cx` and `Referer: <the embed URL>`. No cookies were sent to the CDN.
   */
  headers: { origin: string; referer: string };
}

export interface EpisodeLink {
  /** Label as the site prints it, e.g. `Episode 1170`. */
  label: string;
  /** 64-char hex episode session. */
  session: string;
}
