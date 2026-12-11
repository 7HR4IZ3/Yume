import { createWriteStream } from "node:fs";
import { Readable } from "node:stream";
import { pipeline } from "node:stream/promises";
import { HttpError, ParseError } from "./errors.ts";
import { findTags, textLines } from "./html.ts";
import type { Http } from "./http.ts";
import { decodeInlineScripts } from "./kwikscript.ts";
import type { KwikFileInfo, ResolvedStream } from "./types.ts";
import { unpackAllPacker } from "./unpack.ts";

/**
 * Parse a `kwik.cx/f/<id>` page: the CSRF-protected download form plus file details.
 *
 * On real pages the form is not in the HTML. An obfuscated inline script injects it, so the
 * form is looked for in the decoded scripts first (see `kwikscript.ts`), then in the raw HTML.
 */
export function parseFilePage(html: string, pageUrl: string): KwikFileInfo {
  const formRe = /<form\b[^>]*method\s*=\s*\\?["']?post\\?["']?[^>]*>[\s\S]*?<\/form>/i;
  const form = [...decodeInlineScripts(html), html].map((s) => formRe.exec(s)).find(Boolean);
  if (!form) throw new ParseError("kwik file page: no POST form found (obfuscation changed?)");

  const unescaped = form[0].replace(/\\(["'])/g, "$1");
  const formTag = /<form\b[^>]*>/i.exec(unescaped)![0];
  const action = /action\s*=\s*"([^"]*)"/i.exec(formTag)?.[1];
  const token = findTags(unescaped, "input").find((a) => a.name === "_token")?.value;
  if (!action || !token) throw new ParseError("kwik file page: form action or _token missing");

  // Details are `<strong>Key</strong>: value`, so flattening tags leaves "Key : value".
  const lines = textLines(html);
  const field = (key: string) => new RegExp(`^${key}\\s*:\\s*(.+)$`, "im").exec(lines)?.[1]?.trim() ?? null;
  const titleFile = /<h1[^>]*>\s*([^<]+?)\s*<\/h1>|<title>\s*([^<]*?)\s*(?:::\s*Kwik)?\s*<\/title>/i.exec(html);
  const bytes = /<strong>\s*Size\s*<\/strong>\s*:\s*<abbr[^>]*title="(\d+)\s*Bytes"/i.exec(html)?.[1];

  return {
    formAction: new URL(action, pageUrl).href,
    token,
    fileName: field("File name") ?? titleFile?.[1] ?? titleFile?.[2] ?? null,
    size: field("Size"),
    sizeBytes: bytes ? Number(bytes) : null,
    mime: field("MIME"),
    resolution: field("Resolution"),
    uploaded: field("Uploaded"),
    crc32: field("CRC32"),
    md5: field("MD5"),
    sha1: field("SHA1"),
  };
}

export interface DownloadTarget {
  /** Final file URL (the `Location` of the POST), on the file CDN. */
  url: string;
  info: KwikFileInfo;
}

/**
 * Walk the download handshake observed on kwik:
 *   GET  /f/<id>          -> HTML with form + _token (sets a session cookie)
 *   POST /d/<id> _token=  -> 302 Location: https://<vault>.uwucdn.top/mp4/..?file=<name>.mp4
 *
 * This returns the Location without downloading anything. In testing the CDN host
 * itself was Cloudflare-blocking our client, so fetching the file may need the same
 * browser-derived cookies/UA/IP as a real user.
 */
export async function resolveDownload(http: Http, fileUrl: string): Promise<DownloadTarget> {
  const html = await http.text(fileUrl);
  const info = parseFilePage(html, fileUrl);

  const res = await http.request(info.formAction, {
    method: "POST",
    redirect: "manual",
    referer: fileUrl,
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ _token: info.token }),
  });

  const location = res.headers.get("location");
  if (res.status >= 300 && res.status < 400 && location) {
    return { url: new URL(location, info.formAction).href, info };
  }
  // 419 = CSRF token/session mismatch (cookie jar lost between GET and POST).
  throw new HttpError(info.formAction, res.status);
}

export interface DownloadProgress {
  received: number;
  total: number | null;
}

/** Stream a resolved file URL to disk. Sends a kwik Referer, as a browser following the redirect would. */
export async function downloadFile(
  http: Http,
  fileUrl: string,
  destPath: string,
  onProgress?: (p: DownloadProgress) => void,
): Promise<number> {
  const res = await http.request(fileUrl, { referer: "https://kwik.cx/" });
  if (!res.ok || !res.body) throw new HttpError(fileUrl, res.status);

  const total = Number(res.headers.get("content-length")) || null;
  let received = 0;
  const source = Readable.fromWeb(res.body);
  source.on("data", (chunk: Buffer) => {
    received += chunk.length;
    onProgress?.({ received, total });
  });
  await pipeline(source, createWriteStream(destPath));
  return received;
}

/** Find an HLS playlist URL in embed HTML, unpacking p.a.c.k.e.r blocks when present. */
export function extractPlaylistUrl(html: string): string | null {
  const find = (s: string) =>
    /(?:source|file|src)\s*=\s*['"]([^'"]+\.m3u8[^'"]*)['"]/i.exec(s)?.[1] ??
    /(https?:\/\/[^\s'"\\]+\.m3u8[^\s'"\\]*)/i.exec(s)?.[1] ??
    null;

  const direct = find(html);
  if (direct) return direct;

  // A single <script> can hold several packed blocks (the real embed has two), so check each.
  for (const m of html.matchAll(/<script\b[^>]*>([\s\S]*?)<\/script>/gi)) {
    for (const unpacked of unpackAllPacker(m[1]!)) {
      const hit = find(unpacked);
      if (hit) return hit;
    }
  }
  return null;
}

/**
 * Resolve a `kwik.cx/e/<id>` embed to an HLS playlist.
 * The embed is requested with the animepahe play page as Referer, as the site's iframe does.
 * The playlist URL sits in the embed's second p.a.c.k.e.r script as `const source='...uwu.m3u8'`
 * (checked against a real embed page, see test/fixtures/real/kwik-embed.html).
 */
export async function resolveStream(http: Http, embedUrl: string, referer: string): Promise<ResolvedStream> {
  const html = await http.text(embedUrl, { referer });
  const playlistUrl = extractPlaylistUrl(html);
  if (!playlistUrl) throw new ParseError(`no .m3u8 found in embed ${embedUrl}`);
  return { playlistUrl, headers: { origin: new URL(embedUrl).origin, referer: embedUrl } };
}
