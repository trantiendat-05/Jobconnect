const base = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '');
const readTokens = () => ({ accessToken: localStorage.getItem('jc.access') || '', refreshToken: localStorage.getItem('jc.refresh') || '' });
export function saveTokens(tokens) { localStorage.setItem('jc.access', tokens.accessToken); if (tokens.refreshToken) localStorage.setItem('jc.refresh', tokens.refreshToken); }
export function clearTokens() { localStorage.removeItem('jc.access'); localStorage.removeItem('jc.refresh'); }
let renewal;
export class ApiError extends Error { constructor(status, body, retryAfter) { super(body?.message || `Yêu cầu thất bại (${status})`); this.status = status; this.body = body; const seconds=Number(retryAfter); this.retryAfterSeconds=Number.isFinite(seconds)&&seconds>0?seconds:null; } }
async function request(path, options = {}, allowRefresh = true) {
  const headers = new Headers(options.headers || {}); const { accessToken, refreshToken } = readTokens();
  const publicAuth = /^\/auth\/(login|register\/|refresh|email-verification\/confirm)/.test(path);
  if (accessToken && !publicAuth) headers.set('Authorization', `Bearer ${accessToken}`);
  if (options.body && !(options.body instanceof FormData)) headers.set('Content-Type', 'application/json');
  const response = await fetch(`${base}${path}`, { ...options, headers });
  if (response.status === 401 && allowRefresh && refreshToken && !publicAuth) {
    try {
      if (!renewal) renewal = (async()=>{const renewed=await fetch(`${base}/auth/refresh`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({refreshToken})});if(!renewed.ok)throw new Error('refresh rejected');const tokens=await renewed.json();if(readTokens().refreshToken!==refreshToken)throw new DOMException('Session changed','AbortError');saveTokens(tokens)})().finally(()=>{renewal=null});
      await renewal;
      return request(path, options, false);
    } catch (error) { if(error.name==='AbortError')throw error; if(readTokens().refreshToken===refreshToken){clearTokens(); window.dispatchEvent(new Event('jc:logout'));} }
  }
  if (!response.ok) { let body; try { body = await response.json(); } catch { body = { message: response.statusText }; } throw new ApiError(response.status, body, response.headers.get('Retry-After')); }
  if (response.status === 204) return null;
  if (response.status === 202) return { pending: true };
  const type = response.headers.get('content-type') || '';
  return type.includes('application/json') ? response.json() : response.blob();
}
export const api = {
  get: (p, options) => request(p, options), post: (p, data, options) => request(p, { ...options, method: 'POST', body: JSON.stringify(data) }),
  patch: (p, data) => request(p, { method: 'PATCH', body: JSON.stringify(data) }),
  put: (p, data) => request(p, { method: 'PUT', body: JSON.stringify(data) }),
  delete: (p, options) => request(p, { ...options, method: 'DELETE' }),
  upload: (p, form) => request(p, { method: 'POST', body: form }),
  file: p => request(p)
};
