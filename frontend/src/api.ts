type CsrfResponse = {
  token: string;
  headerName: string;
};

const SAFE_METHODS = ['GET', 'HEAD', 'OPTIONS'];

async function getCsrfToken(): Promise<CsrfResponse> {
  const response = await fetch('/api/csrf', {
    method: 'GET',
    credentials: 'same-origin',
    cache: 'no-store',
  });

  if (!response.ok) {
    throw new Error(`Unable to obtain CSRF token: HTTP ${response.status}`);
  }

  return response.json() as Promise<CsrfResponse>;
}

export async function apiFetch(
  url: string,
  options: RequestInit = {},
): Promise<Response> {
  const method = (options.method ?? 'GET').toUpperCase();

  const headers = new Headers(options.headers);

  if (!SAFE_METHODS.includes(method)) {
    const csrf = await getCsrfToken();
    headers.set(csrf.headerName || 'X-XSRF-TOKEN', csrf.token);
  }

  return fetch(url, {
    ...options,
    method,
    headers,
    credentials: 'same-origin',
  });
}
