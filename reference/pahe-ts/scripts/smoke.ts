/**
 * Live check against the real site, run by hand:
 *
 *   PAHE_COOKIE='cf_clearance=...; ...' PAHE_UA='<same UA as the browser>' npm run smoke
 *
 * Optional: PAHE_BASE (default https://animepahe.pw), PAHE_QUERY (default "one piece"),
 *           KWIK_COOKIE (cookies for kwik.cx, if it needs its own clearance).
 * Flags:    --download-link   also run the kwik handshake for the first download link
 *           --stream          also try to resolve the first stream embed
 * It never downloads a file body.
 */
import { AnimePahe, BlockedError, ChallengeError } from "../src/index.ts";

const cookies: Record<string, string> = {};
const base = process.env.PAHE_BASE ?? "https://animepahe.pw";
if (process.env.PAHE_COOKIE) cookies[new URL(base).host] = process.env.PAHE_COOKIE;
if (process.env.KWIK_COOKIE) cookies["kwik.cx"] = process.env.KWIK_COOKIE;

const pahe = new AnimePahe({ baseUrl: base, cookies, userAgent: process.env.PAHE_UA });
const flags = new Set(process.argv.slice(2));

async function step<T>(name: string, fn: () => Promise<T>): Promise<T> {
  process.stdout.write(`- ${name} ... `);
  try {
    const out = await fn();
    console.log("ok");
    return out;
  } catch (e) {
    console.log("FAILED");
    if (e instanceof ChallengeError) console.error("  Cloudflare challenge: pass it in a browser and supply PAHE_COOKIE + PAHE_UA.");
    else if (e instanceof BlockedError) console.error("  Blocked by Cloudflare. Not retrying.");
    console.error(`  ${e instanceof Error ? e.message : e}`);
    process.exit(1);
  }
}

const results = await step("search", () => pahe.search(process.env.PAHE_QUERY ?? "one piece"));
const anime = results.data[0];
if (!anime) throw new Error("search returned nothing");
console.log(`  ${results.data.length} hits, first: ${anime.title} (${anime.session})`);

const eps = await step("episodes page 1", () => pahe.episodes(anime.session));
console.log(`  ${eps.total} episodes, ${eps.lastPage} pages`);
const ep = eps.data[0];
if (!ep) throw new Error("no episodes");

const play = await step("play page", () => pahe.playPage(anime.session, ep.session));
console.log(`  ${play.sources.length} stream sources, ${play.downloads.length} download links`);

if (flags.has("--download-link")) {
  const link = play.downloads[0];
  if (!link) throw new Error("no download links");
  const kwik = await step("pahe.win -> kwik /f/", () => pahe.resolveShortLink(link.url));
  console.log(`  ${kwik}`);
  const target = await step("kwik download handshake", () => pahe.resolveDownload(kwik));
  console.log(`  ${target.info.fileName} (${target.info.size}) -> ${target.url}`);
}

if (flags.has("--stream")) {
  const src = play.sources.find((s) => s.active) ?? play.sources[0];
  if (!src) throw new Error("no stream sources");
  const stream = await step("resolve stream embed", () => pahe.resolveStream(src.embedUrl, anime.session, ep.session));
  console.log(`  ${stream.playlistUrl}`);
}
