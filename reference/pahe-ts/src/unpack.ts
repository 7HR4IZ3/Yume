/**
 * Unpacks Dean Edwards' "p.a.c.k.e.r" JavaScript packing:
 *   eval(function(p,a,c,k,e,d){...}('payload',base,count,'w1|w2|...'.split('|'),0,{}))
 *
 * Verified against a real kwik `/e/` embed (test/fixtures/real/kwik-embed.html). That page
 * has TWO packed blocks inside a single <script>: a cookie helper, then the player setup
 * holding `const source='...m3u8'`, so use `unpackAllPacker` and search every block.
 * kwik's /f/ page uses a different obfuscator (`_0xe8c` + eval) that this does not handle.
 */

const PACKED = /\}\('((?:[^'\\]|\\[\s\S])*)',\s*(\d+),\s*(\d+),\s*'((?:[^'\\]|\\[\s\S])*)'\.split\('\|'\)/g;

function decode(match: RegExpExecArray): string | null {
  const unescape = (s: string) => s.replace(/\\(['\\])/g, "$1");
  const payload = unescape(match[1]!);
  const base = Number(match[2]);
  const keys = unescape(match[4]!).split("|");
  let count = Number(match[3]);
  if (!(base >= 2 && base <= 62)) return null;

  const encode = (n: number): string =>
    (n < base ? "" : encode(Math.floor(n / base))) +
    ((n %= base) > 35 ? String.fromCharCode(n + 29) : n.toString(36));

  const table = new Map<string, string>();
  while (count--) table.set(encode(count), keys[count] || encode(count));

  return payload.replace(/\b\w+\b/g, (w) => table.get(w) ?? w);
}

/** Decode every packed block in `src`, in order. Empty array when there are none. */
export function unpackAllPacker(src: string): string[] {
  const out: string[] = [];
  for (const m of src.matchAll(PACKED)) {
    const decoded = decode(m as unknown as RegExpExecArray);
    if (decoded !== null) out.push(decoded);
  }
  return out;
}

/** Decode the first packed block in `src`, or null when there is none. */
export function unpackPacker(src: string): string | null {
  return unpackAllPacker(src)[0] ?? null;
}
