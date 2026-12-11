import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { AnimePahe, HttpError, ParseError, extractPlaylistUrl, parseFilePage, unpackPacker } from "../src/index.ts";
import { KWIK_FILE, kwikFileHtml } from "./fixtures.ts";
import { html, mockFetch } from "./helpers.ts";

const CDN =
  "https://vault-04.uwucdn.top/mp4/04/08/a145e400d22d5cfce9f3d11343995d26b8381a7152125c06630383742ca6592f?file=AnimePahe_One_Piece_-_018_720p_HorribleSubs.mp4";

describe("kwik file page", () => {
  it("parses the CSRF form and file details", () => {
    const info = parseFilePage(kwikFileHtml, KWIK_FILE);
    assert.equal(info.formAction, "https://kwik.cx/d/IR2k8KGMHKps");
    assert.equal(info.token, "bH8BbevRav4FNi8DjcO27Y5GsUCczQroxBfoXm7A");
    assert.equal(info.fileName, "AnimePahe_One_Piece_-_018_720p_HorribleSubs.mp4");
    assert.equal(info.size, "116.07 MB");
    assert.equal(info.mime, "video/mp4");
    assert.equal(info.resolution, "1280x720");
    assert.equal(info.md5, "318ab4c4b090d34acc4be35d336b8f7f");
    assert.equal(info.sha1, "11c46313b8040afc1eee2cc9ccd23565ec17727c");
  });

  it("throws ParseError when the form is missing", () => {
    assert.throws(() => parseFilePage("<html></html>", KWIK_FILE), ParseError);
  });
});

describe("resolveDownload", () => {
  it("GETs the page, POSTs the token with the session cookie, and returns the redirect target", async () => {
    const m = mockFetch((c) => {
      if (c.method === "GET") {
        const r = html(kwikFileHtml);
        r.headers.append("set-cookie", "kwik_session=s3ss; path=/; HttpOnly");
        return r;
      }
      return new Response(null, { status: 302, headers: { location: CDN } });
    });
    const pahe = new AnimePahe({ fetch: m.fetch, minIntervalMs: 0 });
    const target = await pahe.resolveDownload(KWIK_FILE);

    assert.equal(target.url, CDN);
    assert.equal(target.info.fileName, "AnimePahe_One_Piece_-_018_720p_HorribleSubs.mp4");

    const post = m.calls[1]!;
    assert.equal(post.method, "POST");
    assert.equal(post.url, "https://kwik.cx/d/IR2k8KGMHKps");
    assert.equal(post.redirect, "manual");
    assert.equal(post.headers.get("cookie"), "kwik_session=s3ss");
    assert.equal(post.headers.get("referer"), KWIK_FILE);
    assert.equal(new URLSearchParams(post.body!).get("_token"), "bH8BbevRav4FNi8DjcO27Y5GsUCczQroxBfoXm7A");
  });

  it("reports a CSRF/session failure (419) as an HttpError", async () => {
    const m = mockFetch((c) => (c.method === "GET" ? html(kwikFileHtml) : new Response("expired", { status: 419 })));
    const pahe = new AnimePahe({ fetch: m.fetch, minIntervalMs: 0 });
    await assert.rejects(pahe.resolveDownload(KWIK_FILE), (e: unknown) => e instanceof HttpError && e.status === 419);
  });
});

describe("stream extraction", () => {
  it("unpackPacker decodes a p.a.c.k.e.r payload", () => {
    const packed = `eval(function(p,a,c,k,e,d){}('0.1(\\'2\\')',62,3,'console|log|hi'.split('|'),0,{}))`;
    assert.equal(unpackPacker(packed), "console.log('hi')");
  });

  it("unpackPacker returns null for ordinary scripts", () => {
    assert.equal(unpackPacker("var a = 1;"), null);
  });

  it("extractPlaylistUrl reads a plain source, a bare URL, or a packed script", () => {
    assert.equal(
      extractPlaylistUrl(`<script>const source='https://vault.example/hls/x/uwu.m3u8';</script>`),
      "https://vault.example/hls/x/uwu.m3u8",
    );
    assert.equal(
      extractPlaylistUrl(`<video data-x="https://vault.example/hls/y/uwu.m3u8?t=1"></video>`),
      "https://vault.example/hls/y/uwu.m3u8?t=1",
    );
    // "0 1 = '2'" -> "const source='https://v.example/a.m3u8'"; the URL is one dictionary word.
    const packed = `<script>eval(function(p,a,c,k,e,d){}('0 1=\\'2\\'',62,3,'const|source|https://v.example/a.m3u8'.split('|'),0,{}))</script>`;
    assert.equal(extractPlaylistUrl(packed), "https://v.example/a.m3u8");
    assert.equal(extractPlaylistUrl("<html>no stream</html>"), null);
  });

  it("resolveStream requests the embed with the play page as Referer", async () => {
    const m = mockFetch(() => html(`<script>const source='https://vault.example/hls/x/uwu.m3u8';</script>`));
    const pahe = new AnimePahe({ fetch: m.fetch, minIntervalMs: 0 });
    const out = await pahe.resolveStream("https://kwik.cx/e/jPkYvpBUYuP2", "anime-s", "ep-s");
    assert.equal(m.calls[0]!.headers.get("referer"), "https://animepahe.pw/play/anime-s/ep-s");
    assert.deepEqual(out, {
      playlistUrl: "https://vault.example/hls/x/uwu.m3u8",
      headers: { origin: "https://kwik.cx", referer: "https://kwik.cx/e/jPkYvpBUYuP2" },
    });
  });
});
