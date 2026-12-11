import { createDecipheriv } from "node:crypto";
import { open } from "node:fs/promises";
import { HttpError, ParseError } from "./errors.ts";
import type { Http } from "./http.ts";

/**
 * kwik serves each embed as a single-quality HLS *media* playlist:
 *   - segments are named `segment-N-v1-a1.jpg` but are AES-128-CBC encrypted MPEG-TS
 *   - one `#EXT-X-KEY` (METHOD=AES-128) with a plain 16-byte key file and no IV attribute
 *   - segment numbers have gaps (1, 5, 6, 7, ...) while `#EXT-X-MEDIA-SEQUENCE` is 1
 *
 * Observed 2026-12-09, owocdn.top, from a real browser session.
 */

export interface HlsKey {
  method: string;
  uri: string;
  /** Explicit IV from the playlist, if any. */
  iv: Buffer | null;
}

export interface HlsSegment {
  url: string;
  duration: number;
  /** Position in the playlist, 0-based. */
  index: number;
  key: HlsKey | null;
  /** 16-byte IV to decrypt this segment with, or null when unencrypted. */
  iv: Buffer | null;
  ivSource: "explicit" | "filename" | "sequence" | null;
}

export interface HlsPlaylist {
  targetDuration: number;
  mediaSequence: number;
  ended: boolean;
  segments: HlsSegment[];
  /** Sum of segment durations in seconds. */
  duration: number;
}

const ivFromNumber = (n: number): Buffer => {
  const iv = Buffer.alloc(16);
  iv.writeBigUInt64BE(BigInt(n), 8);
  return iv;
};

function parseAttrList(s: string): Record<string, string> {
  const out: Record<string, string> = {};
  for (const m of s.matchAll(/([A-Z0-9-]+)=("([^"]*)"|[^,]*)/g)) out[m[1]!] = m[3] ?? m[2]!;
  return out;
}

/**
 * Parse a media playlist.
 *
 * IV rule: an explicit `IV=` wins. Otherwise the IV is the number in the segment file name
 * (`segment-5-v1-a1.jpg` → 5). That is what the stream is actually encrypted with: with the
 * playlist-position rule from the HLS spec (MEDIA-SEQUENCE + index) the first 16 bytes of
 * every segment decrypt wrongly, and the corrupted PAT only goes unnoticed because players
 * resync on a later one. Verified on three real segments, see test/hls.test.ts.
 * Falls back to the spec rule when the file name carries no number.
 */
export function parsePlaylist(text: string, baseUrl: string): HlsPlaylist {
  const lines = text.split(/\r?\n/).map((l) => l.trim());
  if (lines[0] !== "#EXTM3U") throw new ParseError("not an HLS playlist (missing #EXTM3U)");
  if (lines.some((l) => l.startsWith("#EXT-X-STREAM-INF"))) {
    throw new ParseError("master playlist: pick a variant first (kwik embeds are media playlists)");
  }

  let targetDuration = 0;
  let mediaSequence = 0;
  let ended = false;
  let key: HlsKey | null = null;
  let pendingDuration = 0;
  const segments: HlsSegment[] = [];

  for (const line of lines) {
    if (line.startsWith("#EXT-X-TARGETDURATION:")) targetDuration = Number(line.split(":")[1]);
    else if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) mediaSequence = Number(line.split(":")[1]);
    else if (line === "#EXT-X-ENDLIST") ended = true;
    else if (line.startsWith("#EXT-X-KEY:")) {
      const a = parseAttrList(line.slice("#EXT-X-KEY:".length));
      key =
        a["METHOD"] === "NONE"
          ? null
          : {
              method: a["METHOD"] ?? "",
              uri: new URL(a["URI"] ?? "", baseUrl).href,
              iv: a["IV"] ? Buffer.from(a["IV"].replace(/^0x/i, "").padStart(32, "0"), "hex") : null,
            };
      if (key && key.method !== "AES-128") throw new ParseError(`unsupported HLS encryption ${key.method}`);
    } else if (line.startsWith("#EXTINF:")) pendingDuration = parseFloat(line.slice(8));
    else if (line && !line.startsWith("#")) {
      const index = segments.length;
      const url = new URL(line, baseUrl).href;
      let iv: Buffer | null = null;
      let ivSource: HlsSegment["ivSource"] = null;
      if (key) {
        const n = /segment-(\d+)/.exec(url.split("?")[0]!.split("/").pop()!)?.[1];
        if (key.iv) [iv, ivSource] = [key.iv, "explicit"];
        else if (n !== undefined) [iv, ivSource] = [ivFromNumber(Number(n)), "filename"];
        else [iv, ivSource] = [ivFromNumber(mediaSequence + index), "sequence"];
      }
      segments.push({ url, duration: pendingDuration, index, key, iv, ivSource });
      pendingDuration = 0;
    }
  }
  if (segments.length === 0) throw new ParseError("playlist has no segments");
  return {
    targetDuration,
    mediaSequence,
    ended,
    segments,
    duration: segments.reduce((s, x) => s + x.duration, 0),
  };
}

export function decryptSegment(data: Buffer, key: Buffer, iv: Buffer): Buffer {
  const d = createDecipheriv("aes-128-cbc", key, iv); // PKCS#7 padding, as HLS specifies
  return Buffer.concat([d.update(data), d.final()]);
}

export interface HlsDownloadOptions {
  /** Headers the player sent: `Origin: https://kwik.cx`, `Referer: <embed url>`. */
  headers: Record<string, string>;
  /** Parallel segment fetches. Default 4. */
  concurrency?: number;
  retries?: number;
  onProgress?: (p: { done: number; total: number; bytes: number }) => void;
}

/**
 * Download and decrypt a whole stream into one MPEG-TS file (play it with ffmpeg/VLC, or
 * remux: `ffmpeg -i out.ts -c copy out.mp4`). Segments are written in order.
 */
export async function downloadHls(
  http: Http,
  playlistUrl: string,
  destPath: string,
  opts: HlsDownloadOptions,
): Promise<{ segments: number; bytes: number; duration: number }> {
  const fetchBuf = async (url: string): Promise<Buffer> => {
    let lastErr: unknown;
    for (let attempt = 0; attempt <= (opts.retries ?? 2); attempt++) {
      try {
        const res = await http.request(url, { headers: opts.headers, throttle: false });
        if (!res.ok) throw new HttpError(url, res.status);
        return Buffer.from(await res.arrayBuffer());
      } catch (e) {
        lastErr = e;
        if (e instanceof HttpError && e.status >= 400 && e.status < 500) throw e;
        await new Promise((r) => setTimeout(r, 500 * 2 ** attempt));
      }
    }
    throw lastErr;
  };

  const playlist = parsePlaylist((await fetchBuf(playlistUrl)).toString("utf8"), playlistUrl);
  const keys = new Map<string, Buffer>();
  for (const uri of new Set(playlist.segments.flatMap((s) => (s.key ? [s.key.uri] : [])))) {
    const k = await fetchBuf(uri);
    if (k.length !== 16) throw new ParseError(`HLS key at ${uri} is ${k.length} bytes, expected 16`);
    keys.set(uri, k);
  }

  const out = await open(destPath, "w");
  const concurrency = Math.max(1, opts.concurrency ?? 4);
  let bytes = 0;
  try {
    for (let i = 0; i < playlist.segments.length; i += concurrency) {
      const batch = playlist.segments.slice(i, i + concurrency);
      const chunks = await Promise.all(
        batch.map(async (seg) => {
          const raw = await fetchBuf(seg.url);
          return seg.key && seg.iv ? decryptSegment(raw, keys.get(seg.key.uri)!, seg.iv) : raw;
        }),
      );
      for (const c of chunks) {
        await out.write(c);
        bytes += c.length;
      }
      opts.onProgress?.({ done: Math.min(i + concurrency, playlist.segments.length), total: playlist.segments.length, bytes });
    }
  } finally {
    await out.close();
  }
  return { segments: playlist.segments.length, bytes, duration: playlist.duration };
}
