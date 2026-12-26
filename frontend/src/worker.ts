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

    const headers = new Headers(request.headers);

    headers.set('X-Forwarded-Host', url.host);
    headers.set('X-Forwarded-Proto', 'https');

    const backendRequest = new Request(backendUrl, {
      method: request.method,
      headers,
      body:
        request.method === 'GET' || request.method === 'HEAD'
          ? undefined
          : request.body,
      redirect: 'manual',
    });

    return fetch(backendRequest);
  },
};
