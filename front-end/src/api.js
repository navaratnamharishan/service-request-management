// All calls to the backend go through here.
let token = sessionStorage.getItem('token');

export const hasToken = () => Boolean(token);

export function setCredentials(username, password) {
  token = username ? btoa(`${username}:${password}`) : null;
  if (token) sessionStorage.setItem('token', token);
  else sessionStorage.removeItem('token');
}

export async function api(path, { method = 'GET', body } = {}) {
  let response;
  try {
    response = await fetch(`/api${path}`, {
      method,
      headers: {
        ...(token && { Authorization: `Basic ${token}` }),
        ...(body && { 'Content-Type': 'application/json' }),
      },
      body: body && JSON.stringify(body),
    });
  } catch {
    throw new Error('Cannot reach the server. Your input is kept; please try again.');
  }
  const data = response.status === 204 ? null : await response.json().catch(() => null);
  if (!response.ok) {
    const fields = data?.details && !Array.isArray(data.details)
      ? ' ' + Object.entries(data.details).map(([k, v]) => `${k}: ${v}`).join(', ')
      : '';
    const error = new Error((data?.message || `Request failed (${response.status}). Please try again.`) + fields);
    Object.assign(error, { status: response.status, code: data?.code, details: data?.details });
    throw error;
  }
  return data;
}

export const formData = (form) => Object.fromEntries(new FormData(form));
export const when = (iso) => (iso ? new Date(iso).toLocaleString() : '-');
