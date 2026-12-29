// Everything that talks to the server lives here: the token, and one function for every call.
let token = sessionStorage.getItem('token');     // survives a page reload, gone when the tab closes
let onExpired = () => {};

export const onUnauthorized = fn => { onExpired = fn; };
export const setToken = t => { token = t; sessionStorage.setItem('token', t); };
export const clearToken = () => { token = null; sessionStorage.clear(); };

// Reads the token's payload for DISPLAY only. The server is what really verifies it.
export function claims() {
  if (!token) return null;
  try {
    const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
    return payload.exp * 1000 > Date.now() ? payload : null;     // expired counts as logged out
  } catch { return null; }
}

// Always resolves to { ok, status, data }; it never throws, so callers just check ok.
export async function api(method, path, body) {
  const headers = { 'Content-Type': 'application/json' };
  // The token is not sent to the auth endpoints: an expired one would be rejected before login runs
  if (token && !path.startsWith('/api/auth/')) headers.Authorization = 'Bearer ' + token;
  let res;
  try {
    res = await fetch(path, { method, headers, body: body ? JSON.stringify(body) : undefined });
  } catch {
    return { ok: false, status: 0, data: null };                  // server unreachable
  }
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  if (res.status === 401 && token && !path.startsWith('/api/auth/')) onExpired();
  return { ok: res.ok, status: res.status, data };
}

// For files such as the receipt PDF: same token, but the answer is a blob, not JSON
export async function apiBlob(path) {
  let res;
  try {
    res = await fetch(path, { headers: token ? { Authorization: 'Bearer ' + token } : {} });
  } catch {
    return { ok: false, status: 0, blob: null };
  }
  if (res.status === 401 && token) onExpired();
  return { ok: res.ok, status: res.status, blob: res.ok ? await res.blob() : null };
}
