interface Env {
  ASSETS: {
    fetch(request: Request): Promise<Response>;
  };
}

const BACKEND_ORIGIN = 'https://ledgerflow-x1x4.onrender.com';

const PROXY_PATHS = [
  '/api',
  '/oauth2',
  '/login',
  '/logout',
];

const HOP_BY_HOP_HEADERS = [
  'connection',
  'content-length',
  'keep-alive',
  'proxy-authenticate',
  'proxy-authorization',
  'te',
  'trailer',
  'transfer-encoding',
  'upgrade',
];

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    const shouldProxy = PROXY_PATHS.some(
      (path) => url.pathname === path || url.pathname.startsWith(`${path}/`),
    );

    if (!shouldProxy) {
      return env.ASSETS.fetch(request);
    }

    const backendUrl = new URL(
      `${url.pathname}${url.search}`,
      BACKEND_ORIGIN,
    );

    try {
      // Clone the original request against the backend URL so method, body, cookies,
      // content type and other request metadata are preserved consistently.
      const upstreamRequest = new Request(backendUrl, request);
      const headers = new Headers(upstreamRequest.headers);

      // The backend must build redirects and absolute links using the public Worker host.
      headers.delete('host');
      HOP_BY_HOP_HEADERS.forEach((header) => headers.delete(header));
      headers.set('X-Forwarded-Host', url.host);
      headers.set('X-Forwarded-Proto', url.protocol.slice(0, -1));

      const forwardedRequest = new Request(upstreamRequest, {
        headers,
        redirect: 'manual',
      });

      return await fetch(forwardedRequest);
    } catch (error) {
      console.error('LedgerFlow backend proxy request failed', {
        method: request.method,
        path: url.pathname,
        error: error instanceof Error ? error.message : String(error),
      });

      return Response.json(
        { message: 'The LedgerFlow API is temporarily unreachable. Please try again shortly.' },
        {
          status: 502,
          headers: {
            'Cache-Control': 'no-store',
          },
        },
      );
    }
  },
};
