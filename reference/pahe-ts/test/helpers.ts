export interface Call {
  url: string;
  method: string;
  headers: Headers;
  body: string | null;
  redirect: string | undefined;
}

export type Handler = (call: Call) => Response | Promise<Response>;

/** A recording `fetch` stand-in. */
export function mockFetch(handler: Handler) {
  const calls: Call[] = [];
  const fn = (async (input: string | URL | Request, init: RequestInit = {}) => {
    const call: Call = {
      url: String(input),
      method: init.method ?? "GET",
      headers: new Headers(init.headers),
      body: init.body == null ? null : String(init.body),
      redirect: init.redirect,
    };
    calls.push(call);
    return handler(call);
  }) as typeof fetch;
  return { fetch: fn, calls };
}

export const json = (body: unknown, init: ResponseInit = {}) =>
  new Response(JSON.stringify(body), { headers: { "content-type": "application/json" }, ...init });

export const html = (body: string, init: ResponseInit = {}) =>
  new Response(body, { headers: { "content-type": "text/html" }, ...init });
