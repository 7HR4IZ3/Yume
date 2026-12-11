import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { AnimePahe, BlockedError, ChallengeError, ParseError, parsePlayPage, posterThumb } from "../src/index.ts";
import { ANIME, EPISODE, airingPage, animeHtml, playHtml, releasePage, searchPage } from "./fixtures.ts";
import { html, json, mockFetch } from "./helpers.ts";

const make = (handler: Parameters<typeof mockFetch>[0], extra = {}) => {
  const m = mockFetch(handler);
  return { pahe: new AnimePahe({ fetch: m.fetch, minIntervalMs: 0, ...extra }), calls: m.calls };
};

describe("api", () => {
  it("search maps fields and encodes the query", async () => {
    const { pahe, calls } = make(() => json(searchPage));
    const res = await pahe.search("one piece & more");
    assert.equal(calls[0]!.url, "https://animepahe.pw/api?m=search&q=one+piece+%26+more");
    assert.equal(calls[0]!.headers.get("x-requested-with"), "XMLHttpRequest");
    assert.equal(res.total, 1000);
    assert.equal(res.data[0]!.session, ANIME);
    assert.equal(res.data[0]!.score, 8.72);
    assert.equal(res.data[1]!.score, null);
    assert.equal(posterThumb(res.data[0]!.poster), "https://i.animepahe.pw/uploads/posters/0bb/0bbe5a44.th.webp");
  });

  it("episodes maps snake_case and the filler flag", async () => {
    const { pahe, calls } = make(() => json(releasePage(1)));
    const res = await pahe.episodes(ANIME);
    assert.equal(calls[0]!.url, `https://animepahe.pw/api?m=release&id=${ANIME}&sort=episode_desc&page=1`);
    assert.equal(res.lastPage, 40);
    assert.equal(res.perPage, 30);
    assert.equal(res.data[0]!.animeId, 4);
    assert.equal(res.data[0]!.filler, false);
    assert.equal(res.data[0]!.createdAt, "2026-09-27 17:00:09");
  });

  it("allEpisodes walks every page by number, not next_page_url", async () => {
    const { pahe, calls } = make((c) => {
      const page = Number(new URL(c.url).searchParams.get("page"));
      return json(releasePage(page, 3));
    });
    const eps = [];
    for await (const e of pahe.allEpisodes(ANIME)) eps.push(e);
    assert.equal(eps.length, 3);
    assert.deepEqual(
      calls.map((c) => new URL(c.url).searchParams.get("page")),
      ["1", "2", "3"],
    );
    assert.equal(new URL(calls[0]!.url).searchParams.get("sort"), "episode_asc");
  });

  it("airing maps anime + episode sessions", async () => {
    const { pahe } = make(() => json(airingPage));
    const [item] = (await pahe.airing()).data;
    assert.equal(item!.animeSession, "b39c2deb-7961-a9e0-3930-2676fece5e07");
    assert.equal(item!.fansub, "SubsPlease");
    assert.equal(item!.completed, false);
  });

  it("rejects a body without data[]", async () => {
    const { pahe } = make(() => json({ nope: true }));
    await assert.rejects(pahe.search("x"), ParseError);
  });
});

describe("html scraping", () => {
  it("parsePlayPage reads stream sources and download links", () => {
    const p = parsePlayPage(playHtml, ANIME, EPISODE);
    assert.equal(p.title, "One Piece Ep. 18");
    assert.equal(p.defaultEmbedUrl, "https://kwik.cx/e/jPkYvpBUYuP2");
    assert.deepEqual(
      p.sources.map((s) => [s.resolution, s.embedUrl, s.active]),
      [
        [720, "https://kwik.cx/e/lGbjXn9GNCP7", false],
        [1080, "https://kwik.cx/e/jPkYvpBUYuP2", true],
      ],
    );
    assert.equal(p.sources[0]!.fansub, "HorribleSubs");
    assert.equal(p.sources[0]!.audio, "jpn");
    assert.equal(p.sources[0]!.av1, false);
    assert.deepEqual(
      p.downloads.map((d) => [d.url, d.fansub, d.resolution, d.sizeLabel]),
      [
        ["https://pahe.win/UQPxP", "HorribleSubs", 720, "116MB"],
        ["https://pahe.win/dRsZc", "HorribleSubs", 1080, "222MB"],
      ],
    );
  });

  it("parsePlayPage fails loudly when the markup is unrecognisable", () => {
    assert.throws(() => parsePlayPage("<html><body>nothing</body></html>", ANIME, EPISODE), ParseError);
  });

  it("animeInfo extracts external ids from <meta> tags", async () => {
    const { pahe, calls } = make(() => html(animeHtml));
    const info = await pahe.animeInfo(ANIME);
    assert.equal(calls[0]!.url, `https://animepahe.pw/anime/${ANIME}`);
    assert.equal(info.id, 4);
    assert.equal(info.title, "One Piece");
    assert.deepEqual(info.external, { mal: 21, anilist: 21, anidb: 69, kitsu: 12, ann: 836, animePlanet: "one-piece" });
  });

  it("resolveShortLink follows a redirect or an interstitial to a kwik /f/ page", async () => {
    const redirect = make(() => new Response(null, { status: 302, headers: { location: "https://kwik.cx/f/IR2k8KGMHKps" } }));
    assert.equal(await redirect.pahe.resolveShortLink("https://pahe.win/UQPxP"), "https://kwik.cx/f/IR2k8KGMHKps");

    const page = make(() => html(`<a href="https://kwik.cx/f/IR2k8KGMHKps">continue</a>`));
    assert.equal(await page.pahe.resolveShortLink("https://pahe.win/UQPxP"), "https://kwik.cx/f/IR2k8KGMHKps");

    const none = make(() => html("<p>nothing here</p>"));
    await assert.rejects(none.pahe.resolveShortLink("https://pahe.win/UQPxP"), ParseError);
  });
});

describe("transport", () => {
  it("sends configured cookies and user agent, and keeps Set-Cookie values", async () => {
    let n = 0;
    const { pahe, calls } = make(
      () => {
        const h = new Headers({ "content-type": "application/json" });
        if (n++ === 0) h.append("set-cookie", "XSRF-TOKEN=abc; path=/");
        return new Response(JSON.stringify(searchPage), { headers: h });
      },
      { cookies: { "animepahe.pw": "cf_clearance=zzz" }, userAgent: "TestUA/1" },
    );
    await pahe.search("a");
    await pahe.search("b");
    assert.equal(calls[0]!.headers.get("cookie"), "cf_clearance=zzz");
    assert.equal(calls[0]!.headers.get("user-agent"), "TestUA/1");
    assert.equal(calls[1]!.headers.get("cookie"), "cf_clearance=zzz; XSRF-TOKEN=abc");
  });

  it("surfaces a Cloudflare challenge instead of trying to solve it", async () => {
    const { pahe } = make(
      () => new Response("<title>Just a moment...</title>", { status: 403, headers: { "cf-mitigated": "challenge", server: "cloudflare" } }),
    );
    await assert.rejects(pahe.search("x"), ChallengeError);
  });

  it("surfaces a hard Cloudflare block as BlockedError", async () => {
    const { pahe } = make(
      () => new Response("Sorry, you have been blocked", { status: 403, headers: { server: "cloudflare" } }),
    );
    await assert.rejects(pahe.search("x"), BlockedError);
  });
});
