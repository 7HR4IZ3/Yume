/** Base class for everything this library throws on purpose. */
export class PaheError extends Error {
  constructor(message: string, options?: { cause?: unknown }) {
    super(message, options);
    this.name = new.target.name;
  }
}

/**
 * Cloudflare answered with an interactive challenge ("Just a moment...").
 * The client does not try to solve it. Obtain a `cf_clearance` cookie in a real
 * browser (and the same User-Agent) and pass both to the client.
 */
export class ChallengeError extends PaheError {
  readonly url: string;
  constructor(url: string) {
    super(`Cloudflare challenge at ${url}; supply cf_clearance cookie + matching user agent`);
    this.url = url;
  }
}

/** Cloudflare (or the site) refused this client outright ("Sorry, you have been blocked"). */
export class BlockedError extends PaheError {
  readonly url: string;
  readonly status: number;
  constructor(url: string, status: number) {
    super(`Blocked by Cloudflare at ${url} (HTTP ${status}); not retrying`);
    this.url = url;
    this.status = status;
  }
}

export class HttpError extends PaheError {
  readonly url: string;
  readonly status: number;
  constructor(url: string, status: number) {
    super(`HTTP ${status} for ${url}`);
    this.url = url;
    this.status = status;
  }
}

/** The page/JSON did not look like what the parser expects (site markup changed?). */
export class ParseError extends PaheError {}
