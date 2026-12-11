<img src="assets/icon.svg" width="64" height="64" alt="">

# animeland

Created in [T3 Code](https://t3.codes).

A dependency-free TypeScript client for the animepahe site API, the kwik download
handshake and kwik stream embeds. Runs on Node 22.18+ (types are stripped natively).

```ts
import { AnimePahe } from "./src/index.ts";

const pahe = new AnimePahe({
  // Cloudflare is in front of every host. Pass what a real browser obtained:
  cookies: { "animepahe.pw": "cf_clearance=...", "kwik.cx": "cf_clearance=..." },
  userAgent: "<the exact UA that browser sent>",
});

const { data } = await pahe.search("one piece");
const eps = await pahe.episodes(data[0].session, { page: 1 });
const play = await pahe.playPage(data[0].session, eps.data[0].session);

// Streaming path (verified end to end on captured traffic):
const src = play.sources.find((s) => s.active)!;
const stream = await pahe.resolveStream(src.embedUrl, data[0].session, eps.data[0].session);
await pahe.downloadStream(stream, "./ep.ts", { onProgress: (p) => console.log(`${p.done}/${p.total}`) });
// ./ep.ts is decrypted MPEG-TS. Remux: ffmpeg -i ep.ts -c copy ep.mp4

// Download path (not verified past the redirect):
const kwikUrl = await pahe.resolveShortLink(play.downloads[0].url); // pahe.win -> kwik /f/
const { url } = await pahe.resolveDownload(kwikUrl);                // POST /d/<id> -> file URL
await pahe.download(url, "./ep.mp4", (p) => console.log(p.received, p.total));
```

For an in-app player you do not need `downloadStream`: hand `stream.playlistUrl` to hls.js/AVPlayer with
`stream.headers` (`Origin: https://kwik.cx`, `Referer: <embed url>`) on the playlist, key and segment requests.

`npm test` runs the offline suite, `npm run typecheck` checks types, and
`npm run smoke` (see `scripts/smoke.ts`) checks the live site with your cookies.

## How the site works

Observed 2026-12-09 in a real browser session. Everything below the Cloudflare row was
**verified**, except where marked.

| Area | Endpoint | Status |
|---|---|---|
| Search | `GET /api?m=search&q=` → `{total, per_page, current_page, last_page, data[]}`; `total` is capped at 1000 | verified |
| Episode list | `GET /api?m=release&id=<anime uuid>&sort=episode_desc&page=N`, 30 per page; items carry a 64-hex `session` | verified (`episode_asc` assumed) |
| Airing feed | `GET /api?m=airing&page=N`, 12 per page | verified |
| Anime info | `GET /anime/<uuid>`; ids (`mal`, `anilist`, `anidb`, `kitsu`, `ann`) are in `<meta name=...>` tags | verified |
| Play page | `GET /play/<anime uuid>/<episode hex>`; server-rendered. Streams are `button[data-src=https://kwik.cx/e/<id>]` with `data-fansub/resolution/audio/av1`; downloads are `a[href=https://pahe.win/<id>]` labelled `Fansub · 720p (116MB)`. The episode dropdown (`#scrollArea`) lists **every** episode, so one request replaces 40 API pages | verified (real page) |
| Short link | `GET pahe.win/<id>` returns `200` with a 5 s "Continue" countdown page. The kwik URL is already in the HTML (`$("a.redirect").attr("href","https://kwik.cx/f/<id>")`); the countdown is client-side only, so no waiting is needed. Titled "Just a moment..." but it is not a Cloudflare challenge | verified (real page) |
| Kwik file page | `GET kwik.cx/f/<id>` has **no form in its HTML**. An obfuscated inline script (`eval(function(bY,Va,sW,Yr,RG,Zn){..}("payload",..))`, identifiers randomised per response) injects `<form action="https://kwik.cx/d/<id>" method="POST"><input name="_token">` into `.adSense:eq(N)`. `src/kwikscript.ts` decodes it as a pure string transform, nothing is evaluated. File details are `<strong>Key</strong>: value`; exact size is in `<abbr title="68631489 Bytes">`. The `_token` was identical across three captures, so it is session-bound | verified (3 real pages) |
| Kwik session | `kwik_session` (HttpOnly) and `srv` cookies are set by `/f/` and `/e/`; the browser also held `cf_clearance`. A `POST /f/<id>` with a long hashed field name and a `__cf_chl_tk` referer in the captures is Cloudflare's challenge answer, not part of the app flow | verified |
| Download | `POST /d/<id>` with `_token` → `302` to `https://vault-NN.uwucdn.top/mp4/..?file=<name>.mp4` | seen once in the live preview; **not in any HAR** |
| File CDN | `uwucdn.top` returned Cloudflare "you have been blocked" to the research browser | **blocked, body never fetched** |
| Stream embed | `GET kwik.cx/e/<id>` with the play page as Referer. The HTML holds two p.a.c.k.e.r blocks in one `<script>`; the second has `const source='https://vault-NN.owocdn.top/stream/NN/NN/<hash>/uwu.m3u8'` | verified (real page) |
| HLS | Single-quality media playlist, ~1416 s / 142 segments for a 24-min episode. `#EXT-X-KEY AES-128` with a 16-byte `mon.key`, no `IV=`. Segments are named `segment-N-v1-a1.jpg` but are encrypted MPEG-TS (H.264 + AAC). Player sends `Origin: https://kwik.cx`, `Referer: <embed>`, **no cookies**; CORS is `*`. Segment numbers have gaps (1, 5, 6, ...) | verified (real playlist, key, 3 segments decrypted and probed with ffprobe) |
| IV | The IV is the number in the segment **file name**, not `MEDIA-SEQUENCE + index` as the spec says. With the spec rule the first 16 bytes of each segment are garbage, which players hide by resyncing on a later PAT. Evidence: the PAT's last byte is `0xef` in all three samples only under the filename rule | verified (indirectly, see `test/real.test.ts`) |
| Cloudflare | `animepahe.pw` and `kwik.cx` each run an interactive Turnstile; `cf_clearance` is per host and tied to the User-Agent. Stream CDN (`owocdn.top`) needed no cookies in the browser | verified |

The API is same-origin and unauthenticated apart from Cloudflare. There is no app-level token,
and responses send `cache-control: max-age=15`.

## What is not verified

- The `POST /d/<id>` → `302` hop and the file fetch itself. None of the captured HARs contain them
  (the browser did not record the download navigation), and in the one live attempt `uwucdn.top`
  refused the research browser. The page, form and token handling are verified; the redirect and
  CDN behaviour are not. Whether `uwucdn.top` accepts a non-browser client is unknown.
- The `kwik.cx` page obfuscation is randomised per response. Three captures decode, but a change in
  the algorithm would raise `ParseError("no POST form found (obfuscation changed?)")`.
- Everything stream-related was checked on captured data (HAR), not by this client making live
  requests. Whether `owocdn.top` serves a non-browser client with just `Origin` + `Referer` +
  User-Agent is untested. Run `npm run smoke -- --download-link --stream` with real cookies.
- Only the 1080p SubsPlease variant of one episode was captured. Other fansubs/resolutions, AV1
  variants and multi-audio releases are assumed to share the structure.
- `test/fixtures.ts` (the older, synthetic fixtures) is reconstructed; `test/fixtures/real/` is real.
- The full synopsis is in `.anime-synopsis` on the anime page; `animeInfo` only returns the
  site's truncated `og:description`.

## Cloudflare

The client never tries to solve or evade a challenge. A challenge raises `ChallengeError` and a hard block
raises `BlockedError`; neither is retried. Your app has to get clearance the way a user would, for example
a webview the user passes the check in, then hand the cookies and UA to the client. Requests are spaced
300 ms apart per host by default (`minIntervalMs`).
