import { BlockedError, ChallengeError, HttpError } from "./errors.ts";

export interface HttpOptions {
  /** Cookie header(s) to start with, keyed by host: `{ "animepahe.pw": "cf_clearance=...; ..." }`. */
  cookies?: Record<string, string>;
  /**
   * Must be the same User-Agent the browser used when it obtained `cf_clearance`,
   * otherwise Cloudflare rejects the cookie.
   */
  userAgent?: string;
  /** Injectable for tests or custom transports. */
  fetch?: typeof fetch;
  /** Minimum gap between requests to the same host. Default 300 ms. */
  minIntervalMs?: number;
  timeoutMs?: number;
}

export interface RequestOptions extends Omit<RequestInit, "redirect"> {
  referer?: string;
  /** `manual` returns 30x responses instead of following them. Default `follow`. */
  redirect?: "follow" | "manual";
  /** Set false to skip the per-host spacing (used for bulk CDN segment fetches). Default true. */
  throttle?: boolean;
}

const DEFAULT_UA =
  "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

export function parseCookieHeader(header: string): Map<string, string> {
  const out = new Map<string, string>();
  for (const part of header.split(";")) {
    const i = part.indexOf("=");
    if (i <= 0) continue;
    out.set(part.slice(0, i).trim(), part.slice(i + 1).trim());
  }
  return out;
}

/**
 * Thin fetch wrapper: per-host cookie jar, polite rate limit, and Cloudflare
 * detection. It deliberately does NOT attempt to solve or evade challenges.
 */
export class Http {
  readonly userAgent: string;
  readonly timeoutMs: number;
  #fetch: typeof fetch;
  #jar = new Map<string, Map<string, string>>();
  #minInterval: number;
  #lastRequest = new Map<string, number>();

  constructor(opts: HttpOptions = {}) {
    this.userAgent = opts.userAgent ?? DEFAULT_UA;
    this.timeoutMs = opts.timeoutMs ?? 30_000;
    this.#fetch = opts.fetch ?? fetch;
    this.#minInterval = opts.minIntervalMs ?? 300;
    for (const [host, header] of Object.entries(opts.cookies ?? {})) {
      this.#jar.set(host, parseCookieHeader(header));
    }
  }

  /** Current cookies for a host as a `Cookie` header value. */
  cookieHeader(host: string): string {
    const jar = this.#jar.get(host);
    if (!jar) return "";
    return [...jar].map(([k, v]) => `${k}=${v}`).join("; ");
  }

  setCookie(host: string, name: string, value: string): void {
    let jar = this.#jar.get(host);
    if (!jar) this.#jar.set(host, (jar = new Map()));
    jar.set(name, value);
  }

  async request(url: string, init: RequestOptions = {}): Promise<Response> {
    const u = new URL(url);
    if (init.throttle !== false) await this.#throttle(u.host);

    const headers = new Headers(init.headers);
    if (!headers.has("user-agent")) headers.set("user-agent", this.userAgent);
    if (!headers.has("accept")) headers.set("accept", "*/*");
    const cookie = this.cookieHeader(u.host);
    if (cookie && !headers.has("cookie")) headers.set("cookie", cookie);
    if (init.referer) headers.set("referer", init.referer);

    const { referer: _referer, throttle: _throttle, ...rest } = init;
    const res = await this.#fetch(url, {
      ...rest,
      headers,
      redirect: init.redirect ?? "follow",
      signal: init.signal ?? AbortSignal.timeout(this.timeoutMs),
    });

    this.#storeCookies(u.host, res);
    await this.#checkCloudflare(url, res);
    return res;
  }

  async text(url: string, init?: RequestOptions): Promise<string> {
    const res = await this.request(url, init);
    if (!res.ok) throw new HttpError(url, res.status);
    return res.text();
  }

  async json<T>(url: string, init?: RequestOptions): Promise<T> {
    const res = await this.request(url, init);
    if (!res.ok) throw new HttpError(url, res.status);
    return (await res.json()) as T;
  }

  async #throttle(host: string): Promise<void> {
    const last = this.#lastRequest.get(host) ?? 0;
    const wait = last + this.#minInterval - Date.now();
    // Reserve the slot before sleeping so concurrent callers queue up.
    this.#lastRequest.set(host, Math.max(Date.now(), last + this.#minInterval));
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
  }

  #storeCookies(host: string, res: Response): void {
    for (const line of res.headers.getSetCookie?.() ?? []) {
      const [pair = "", ...attrs] = line.split(";");
      const i = pair.indexOf("=");
      if (i <= 0) continue;
      const name = pair.slice(0, i).trim();
      const value = pair.slice(i + 1).trim();
      const expired = attrs.some((a) => /^\s*max-age\s*=\s*0\s*$/i.test(a));
      if (expired || value === "") this.#jar.get(host)?.delete(name);
      else this.setCookie(host, name, value);
    }
  }

  async #checkCloudflare(url: string, res: Response): Promise<void> {
    if (res.headers.get("cf-mitigated") === "challenge") throw new ChallengeError(url);
    const fromCloudflare = res.headers.get("server")?.toLowerCase() === "cloudflare";
    if (fromCloudflare && (res.status === 403 || res.status === 1020 || res.status === 429)) {
      const body = await res.clone().text().catch(() => "");
      if (/just a moment|verify you are human/i.test(body)) throw new ChallengeError(url);
      if (/you have been blocked|attention required/i.test(body) || res.status !== 429) {
        throw new BlockedError(url, res.status);
      }
    }
  }
}
