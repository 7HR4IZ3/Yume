/**
 * Fixtures mirror what was observed on the live site on 2026-12-09.
 * JSON bodies are real (trimmed). HTML bodies are reconstructed around the
 * attributes/labels that were observed, since full pages could not be saved.
 */

export const ANIME = "23628dfb-5781-b56b-d8ca-c33b34926263";
export const EPISODE = "4181c5479b075e72d17620597297d9e2ac7a8647aca1f1c5f8c404960cbe8576";

export const releasePage = (page: number, lastPage = 40) => ({
  total: 1180,
  per_page: 30,
  current_page: page,
  last_page: lastPage,
  next_page_url: "https://animepahe.pw/api?page=2",
  prev_page_url: null,
  from: 1,
  to: 30,
  data: [
    {
      id: 78129 - page,
      anime_id: 4,
      episode: 1180 - page,
      episode2: 0,
      edition: "",
      title: "",
      snapshot: "https://i.animepahe.pw/uploads/snapshots/ce2/ce2fe6de.sm.webp",
      disc: "",
      audio: "jpn",
      duration: "00:23:35",
      session: "8c0ee8e249ec886e75a310fed1bdbdd3b91c70a8544de6ed0436f6348633d1ae",
      filler: 0,
      created_at: "2026-09-27 17:00:09",
    },
  ],
});

export const searchPage = {
  total: 1000,
  per_page: 8,
  current_page: 1,
  last_page: 125,
  data: [
    {
      id: 4,
      title: "One Piece",
      type: "TV",
      episodes: 0,
      status: "Currently Airing",
      season: "Fall",
      year: 1999,
      score: 8.72,
      poster: "https://i.animepahe.pw/uploads/posters/0bb/0bbe5a44.webp",
      session: ANIME,
    },
    {
      id: 3778,
      title: "One Piece: The Movie",
      type: "Movie",
      episodes: 1,
      status: "Finished Airing",
      season: "Spring",
      year: 2000,
      score: null,
      poster: "https://i.animepahe.pw/uploads/posters/bed/bed93fd9.webp",
      session: "22a25e3b-ec0f-92e6-d25f-8d0ea9432ed5",
    },
  ],
};

export const airingPage = {
  total: 6531,
  per_page: 12,
  current_page: 1,
  last_page: 545,
  data: [
    {
      id: 79264,
      anime_id: 6899,
      anime_title: "Suikoden: The Anime",
      anime_session: "b39c2deb-7961-a9e0-3930-2676fece5e07",
      episode: 10,
      episode2: 0,
      edition: "",
      fansub: "SubsPlease",
      snapshot: "https://i.animepahe.pw/uploads/snapshots/14c/14c407ed.sm.webp",
      disc: "",
      session: "1908a5bf571179cc277c62422cfd5608ac984a7fdc6c6033c97ddb1d4ed6ff8f",
      filler: 0,
      created_at: "2026-12-08 15:14:13",
      completed: 0,
    },
  ],
};

export const playHtml = `<!doctype html><html><head>
<title>One Piece Ep. 18 :: animepahe</title>
<script>
        let url = "https://kwik.cx/e/jPkYvpBUYuP2";
    </script></head><body>
<div id="resolutionMenu">
  <button class="dropdown-item" data-src="https://kwik.cx/e/lGbjXn9GNCP7" data-url="https://kwik.cx/e/lGbjXn9GNCP7" data-fansub="HorribleSubs" data-resolution="720" data-audio="jpn" data-av1="0">HorribleSubs &middot; 720p</button>
  <button class="dropdown-item active" data-src="https://kwik.cx/e/jPkYvpBUYuP2" data-url="https://kwik.cx/e/jPkYvpBUYuP2" data-fansub="HorribleSubs" data-resolution="1080" data-audio="jpn" data-av1="0">HorribleSubs &middot; 1080p</button>
</div>
<div id="pickDownload">
  <a href="https://pahe.win/UQPxP" class="dropdown-item" target="_blank">HorribleSubs &middot; 720p <span class="badge">(116MB)</span></a>
  <a href="https://pahe.win/dRsZc" class="dropdown-item" target="_blank">HorribleSubs &middot; 1080p (222MB)</a>
</div></body></html>`;

export const animeHtml = `<html><head>
<meta name="viewport" content="width=device-width,user-scalable=0">
<meta property="og:title" content="One Piece">
<meta property="og:description" content="Barely surviving in a barrel after passing through a terrible whirlpool at sea, carefree Monkey D.">
<meta property="og:image" content="https://i.animepahe.pw/uploads/posters/0bb/0bbe5a44.webp">
<meta name="id" content="4"><meta name="anidb" content="69"><meta name="anilist" content="21">
<meta name="anime_planet" content="one-piece"><meta name="ann" content="836">
<meta name="kitsu" content="12"><meta name="mal" content="21">
</head><body></body></html>`;

export const KWIK_FILE = "https://kwik.cx/f/IR2k8KGMHKps";

export const kwikFileHtml = `<html><head><title>AnimePahe_One_Piece_-_018_720p_HorribleSubs.mp4 :: Kwik</title></head><body>
<h1>AnimePahe_One_Piece_-_018_720p_HorribleSubs.mp4</h1>
<form action="https://kwik.cx/d/IR2k8KGMHKps" method="POST"><input type="hidden" name="_token" value="bH8BbevRav4FNi8DjcO27Y5GsUCczQroxBfoXm7A"><button type="submit" class="button"><span>Download&nbsp;(116.07 MB)</span></button></form>
<h2>File Details</h2>
<p><strong>File name:</strong> AnimePahe_One_Piece_-_018_720p_HorribleSubs.mp4</p>
<p>MIME: video/mp4</p><p>Extension: mp4</p><p>Size: 116.07 MB</p><p>Resolution: 1280x720</p>
<p>Uploaded: 2019-12-12 09:56:07</p><p>CRC32: 07de04eb</p><p>MD5: 318ab4c4b090d34acc4be35d336b8f7f</p>
<p>SHA1: 11c46313b8040afc1eee2cc9ccd23565ec17727c</p>
</body></html>`;
