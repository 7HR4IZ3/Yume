/**
 * Tests against data captured from the real site (HAR export, 2026-12-09):
 *   fixtures/real/kwik-embed.html     verbatim kwik.cx/e/<id> page
 *   fixtures/real/play-page.html      real play page, episode list cut from 1180 to 5 entries
 *   fixtures/real/playlist-head.m3u8  real playlist, first 6 of 142 segments
 *   fixtures/real/hls-sample.json     real key + first 32 ciphertext bytes of segments 1, 5, 6
 */
import assert from "node:assert/strict";
import { createCipheriv, createDecipheriv } from "node:crypto";
import { mkdtemp, readFile, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import {
  AnimePahe,
  decodeInlineScripts,
  decryptSegment,
  extractPlaylistUrl,
  parseFilePage,
  parsePlayPage,
  parsePlaylist,
} from "../src/index.ts";
import { html, mockFetch } from "./helpers.ts";

const real = (name: string) => readFile(new URL(`./fixtures/real/${name}`, import.meta.url), "utf8");

const PLAYLIST_URL =
  "https://vault-16.owocdn.top/stream/16/05/c28c62c7572913226f70c6b934ee6d9ce2cad92fbc85e4723cc1a15f9880c912/uwu.m3u8";
const EMBED = "https://kwik.cx/e/AXwvzIq8MUpc";
const ANIME = "23628dfb-5781-b56b-d8ca-c33b34926263";
const EP = "1b1d23514a730c104d9e582b4f4a757ed2e9025f56b8265a28c62d47af536fec";

describe("real kwik embed", () => {
  it("finds the playlist URL inside the second packed script", async () => {
    assert.equal(extractPlaylistUrl(await real("kwik-embed.html")), PLAYLIST_URL);
  });

  it("resolveStream returns the playlist and the headers the player sent", async () => {
    const m = mockFetch(async () => html(await real("kwik-embed.html")));
    const pahe = new AnimePahe({ fetch: m.fetch, minIntervalMs: 0 });
    const s = await pahe.resolveStream(EMBED, ANIME, EP);
    assert.equal(s.playlistUrl, PLAYLIST_URL);
    assert.deepEqual(s.headers, { origin: "https://kwik.cx", referer: EMBED });
    assert.equal(m.calls[0]!.headers.get("referer"), `https://animepahe.pw/play/${ANIME}/${EP}`);
  });
});

describe("real play page", () => {
  it("parses streams, downloads, default embed and the episode list", async () => {
    const p = parsePlayPage(await real("play-page.html"), ANIME, EP);
    assert.equal(p.title, "One Piece Ep. 1170");
    assert.equal(p.defaultEmbedUrl, EMBED);
    assert.deepEqual(
      p.sources.map((s) => [s.fansub, s.resolution, s.embedUrl, s.active]),
      [
        ["SubsPlease", 360, "https://kwik.cx/e/pVnNjmbSEfDh", false],
        ["SubsPlease", 720, "https://kwik.cx/e/8syA8XDiEMfT", false],
        ["SubsPlease", 1080, EMBED, true],
      ],
    );
    assert.deepEqual(
      p.downloads.map((d) => [d.url, d.resolution, d.sizeLabel]),
      [
        ["https://pahe.win/oOTTG", 360, "65MB"],
        ["https://pahe.win/CnOEO", 720, "156MB"],
        ["https://pahe.win/qAqoE", 1080, "255MB"],
      ],
    );
    assert.equal(p.episodes.length, 5);
    assert.deepEqual(p.episodes[0], {
      label: "Episode 1",
      session: "5108fdeb7ed838f4b95003ef31a1bbda139ea179b06743b4def1b0d4173bdb00",
    });
    assert.match(p.episodes.at(-1)!.session, /^[0-9a-f]{64}$/);
  });
});

describe("real HLS playlist", () => {
  it("parses key, durations and gapped segment numbers", async () => {
    const pl = parsePlaylist(await real("playlist-head.m3u8"), PLAYLIST_URL);
    assert.equal(pl.segments.length, 6);
    assert.equal(pl.mediaSequence, 1);
    assert.equal(pl.targetDuration, 18);
    assert.equal(pl.ended, true);
    assert.equal(pl.segments[0]!.key!.method, "AES-128");
    assert.equal(pl.segments[0]!.key!.uri, PLAYLIST_URL.replace("uwu.m3u8", "mon.key"));
    assert.deepEqual(
      pl.segments.map((s) => s.url.split("/").pop()),
      ["segment-1-v1-a1.jpg", "segment-5-v1-a1.jpg", "segment-6-v1-a1.jpg", "segment-7-v1-a1.jpg", "segment-8-v1-a1.jpg", "segment-9-v1-a1.jpg"],
    );
    assert.equal(pl.segments[1]!.duration, 13.263);
    assert.ok(pl.segments.every((s) => s.ivSource === "filename"));
    assert.equal(pl.segments[1]!.iv!.readUInt32BE(12), 5); // segment-5 → IV 5, not playlist position 2
  });

  it("the filename IV is the one the stream is encrypted with", async () => {
    const sample = JSON.parse(await real("hls-sample.json")) as { keyHex: string; segments: Record<string, string> };
    const key = Buffer.from(sample.keyHex, "hex");
    const iv = (n: number) => Buffer.from(n.toString(16).padStart(32, "0"), "hex");
    // Decrypt only the sampled first 32 bytes (padding off: it is a partial read of the segment).
    const head = (hex: string, ivBuf: Buffer) => {
      const d = createDecipheriv("aes-128-cbc", key, ivBuf);
      d.setAutoPadding(false);
      return d.update(Buffer.from(hex, "hex")).subarray(0, 16).toString("hex");
    };

    // The first TS packet is the PAT, which is identical in every segment except its continuity
    // counter (byte 3). With the filename IV all three segments agree on the last byte of the
    // first block (0xef); with the playlist-position IV they do not.
    const byFilename = ["1", "5", "6"].map((n) => head(sample.segments[n]!, iv(Number(n))));
    assert.deepEqual(byFilename, [
      "474000100000b00d0001c100000001ef",
      "474000140000b00d0001c100000001ef",
      "474000150000b00d0001c100000001ef",
    ]);
    const byPosition = ["1", "5", "6"].map((n, i) => head(sample.segments[n]!, iv(i + 1)));
    assert.notEqual(new Set(byPosition.map((h) => h.slice(-2))).size, 1);
  });
});

describe("real pahe.win interstitial", () => {
  it("gets the kwik URL from the page without waiting for the 5 s countdown", async () => {
    // The 'Continue' link is only swapped in client-side; the target is already in the HTML.
    const m = mockFetch(async () => html(await real("pahewin-interstitial.html")));
    const pahe = new AnimePahe({ fetch: m.fetch, minIntervalMs: 0 });
    assert.equal(await pahe.resolveShortLink("https://pahe.win/oOTTG"), "https://kwik.cx/f/mVnDw4OsaMXg");
    assert.equal(m.calls[0]!.redirect, "manual");
  });
});

describe("real kwik /f/ page", () => {
  const FILE = "https://kwik.cx/f/mVnDw4OsaMXg";

  it("has no static form; the decoder finds the injected one", async () => {
    const page = await real("kwik-file-page.html");
    assert.equal(/<form\b/i.test(page), false);
    assert.equal(page.includes("_token"), false);
    const decoded = decodeInlineScripts(page);
    assert.equal(decoded.length, 1);
    assert.match(decoded[0]!, /<form action="https:\/\/kwik\.cx\/d\/mVnDw4OsaMXg" method="POST">/);
  });

  it("parseFilePage reads the form and the file details", async () => {
    const info = parseFilePage(await real("kwik-file-page.html"), FILE);
    assert.equal(info.formAction, "https://kwik.cx/d/mVnDw4OsaMXg");
    assert.equal(info.token, "dA5Q1UvCgIPm0kSCB5C7pci1Ea9upVFZiA9FIdwF");
    assert.equal(info.fileName, "AnimePahe_One_Piece_-_1170_360p_SubsPlease.mp4");
    assert.equal(info.size, "65.45 MB");
    assert.equal(info.sizeBytes, 68631489);
    assert.equal(info.mime, "video/mp4");
    assert.equal(info.resolution, "636x360");
    assert.equal(info.uploaded, "2026-07-19 16:58:23");
    assert.equal(info.crc32, "1b8bf15e");
    assert.equal(info.md5, "d35b757432f81c3b117fdf52657acf51");
  });

  it("decodes a second capture whose identifiers, parameters and layout differ", async () => {
    const a = await real("kwik-file-page.html");
    const b = await real("kwik-file-page-b.html");
    assert.notEqual(/_0x[0-9a-f]+/.exec(a)?.[0], /_0x[0-9a-f]+/.exec(b)?.[0]);
    const info = parseFilePage(b, FILE);
    assert.equal(info.formAction, "https://kwik.cx/d/mVnDw4OsaMXg");
    assert.equal(info.token, "dA5Q1UvCgIPm0kSCB5C7pci1Ea9upVFZiA9FIdwF");
    assert.equal(info.sizeBytes, 68631489);
  });

  it("runs the whole handshake against the real page: session cookie, token POST, 302", async () => {
    const CDN = "https://vault-16.uwucdn.top/mp4/16/05/abc?file=AnimePahe_One_Piece_-_1170_360p_SubsPlease.mp4";
    const m = mockFetch(async (c) => {
      if (c.method === "GET") {
        const r = html(await real("kwik-file-page.html"));
        r.headers.append("set-cookie", "kwik_session=sess1; path=/; HttpOnly");
        return r;
      }
      return new Response(null, { status: 302, headers: { location: CDN } });
    });
    const pahe = new AnimePahe({ fetch: m.fetch, minIntervalMs: 0, cookies: { "kwik.cx": "cf_clearance=cf1" } });
    const target = await pahe.resolveDownload(FILE);
    assert.equal(target.url, CDN);
    assert.equal(target.info.sizeBytes, 68631489);
    const post = m.calls[1]!;
    assert.equal(post.url, "https://kwik.cx/d/mVnDw4OsaMXg");
    assert.equal(post.headers.get("cookie"), "cf_clearance=cf1; kwik_session=sess1");
    assert.equal(new URLSearchParams(post.body!).get("_token"), "dA5Q1UvCgIPm0kSCB5C7pci1Ea9upVFZiA9FIdwF");
  });

  it("fails clearly when the page has no recognisable form", () => {
    assert.throws(() => parseFilePage("<html><script>var a=1</script></html>", FILE), /no POST form/);
  });
});

describe("downloadStream", () => {
  it("fetches key + segments with the player's headers, decrypts, and writes them in order", async () => {
    const key = Buffer.from("bbacdcc888b5be98cd206dcb8fabbd0d", "hex");
    const plain = new Map<number, Buffer>([
      [1, Buffer.from("A".repeat(200))],
      [5, Buffer.from("B".repeat(333))],
      [6, Buffer.from("C".repeat(17))],
    ]);
    const encrypted = new Map<number, Buffer>();
    for (const [n, buf] of plain) {
      const iv = Buffer.alloc(16);
      iv.writeUInt32BE(n, 12);
      const c = createCipheriv("aes-128-cbc", key, iv);
      encrypted.set(n, Buffer.concat([c.update(buf), c.final()]));
    }
    const base = "https://vault-01.owocdn.top/stream/x/";
    const playlist = [
      "#EXTM3U",
      "#EXT-X-TARGETDURATION:10",
      `#EXT-X-KEY:METHOD=AES-128,URI="${base}mon.key"`,
      "#EXT-X-MEDIA-SEQUENCE:1",
      ...[1, 5, 6].flatMap((n) => ["#EXTINF:10.0,", `${base}segment-${n}-v1-a1.jpg`]),
      "#EXT-X-ENDLIST",
    ].join("\n");

    const m = mockFetch((c) => {
      if (c.url.endsWith("uwu.m3u8")) return new Response(playlist);
      if (c.url.endsWith("mon.key")) return new Response(new Uint8Array(key));
      const n = Number(/segment-(\d+)-/.exec(c.url)![1]);
      return new Response(new Uint8Array(encrypted.get(n)!));
    });
    const pahe = new AnimePahe({ fetch: m.fetch });
    const dir = await mkdtemp(join(tmpdir(), "animeland-"));
    try {
      const progress: number[] = [];
      const out = join(dir, "ep.ts");
      const res = await pahe.downloadStream(
        { playlistUrl: `${base}uwu.m3u8`, headers: { origin: "https://kwik.cx", referer: EMBED } },
        out,
        { concurrency: 2, onProgress: (p) => progress.push(p.done) },
      );
      assert.equal(res.segments, 3);
      assert.equal(res.duration, 30);
      assert.deepEqual(await readFile(out), Buffer.concat([...plain.values()]));
      assert.deepEqual(progress, [2, 3]);
      for (const c of m.calls) {
        assert.equal(c.headers.get("origin"), "https://kwik.cx");
        assert.equal(c.headers.get("referer"), EMBED);
        assert.equal(c.headers.get("cookie"), null);
      }
    } finally {
      await rm(dir, { recursive: true, force: true });
    }
  });

  it("decryptSegment round-trips", () => {
    const key = Buffer.alloc(16, 7);
    const iv = Buffer.alloc(16, 1);
    const c = createCipheriv("aes-128-cbc", key, iv);
    const enc = Buffer.concat([c.update("hello world"), c.final()]);
    assert.equal(decryptSegment(enc, key, iv).toString(), "hello world");
  });
});
