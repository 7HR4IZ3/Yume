/**
 * kwik's `/f/<id>` page ships NO download form in its HTML. An inline script builds it at
 * runtime (`$('.adSense:eq(N)').html('<form action="/d/<id>" ...><input name="_token" ...>')`),
 * and that script is obfuscated. Identifier names (`_0xc14e`, `_0xe84c`, ...) and the call
 * parameters change on every response, but the algorithm does not:
 *
 *   eval(function(bY, Va, sW, Yr, RG, Zn){ ... }("PAYLOAD", Va, "SW", Yr, RG, Zn))
 *
 * PAYLOAD is a run of groups, each terminated by the character `SW[RG]`. In a group every
 * character `SW[j]` stands for the digit `j`; the digits are read in base `RG`, and
 * `value - Yr` is a byte of the decoded UTF-8 source.
 *
 * This is a pure string transform. Nothing from the page is evaluated. Verified on three
 * real responses (test/fixtures/real/kwik-file-page*.html).
 */

const CALL = /\}\(\s*"([^"\\]*)"\s*,\s*(\d+)\s*,\s*"([^"\\]*)"\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)\s*\)/;

export function decodeObfuscatedScript(script: string): string | null {
  if (!script.includes("fromCharCode")) return null;
  const m = CALL.exec(script);
  if (!m) return null;

  const payload = m[1]!;
  const alphabet = m[3]!;
  const offset = Number(m[4]);
  const base = Number(m[5]);
  const terminator = alphabet[base];
  if (!terminator || base < 2 || base > 36) return null;

  const bytes: number[] = [];
  for (let i = 0; i < payload.length; i++) {
    let group = "";
    while (i < payload.length && payload[i] !== terminator) group += payload[i++];
    for (let j = 0; j < alphabet.length; j++) group = group.split(alphabet[j]!).join(String(j));
    const value = parseInt(group, base);
    if (!Number.isFinite(value)) return null;
    bytes.push(value - offset);
  }
  if (bytes.some((b) => b < 0 || b > 255)) return null;
  return Buffer.from(bytes).toString("utf8");
}

/** Decode every obfuscated inline script in a page. Scripts that do not match are skipped. */
export function decodeInlineScripts(html: string): string[] {
  const out: string[] = [];
  for (const m of html.matchAll(/<script\b(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi)) {
    const decoded = decodeObfuscatedScript(m[1]!);
    if (decoded) out.push(decoded);
  }
  return out;
}
