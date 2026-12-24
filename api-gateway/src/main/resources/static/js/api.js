// Calls to the API gateway. The page is served by the gateway itself, so all paths are relative.

const KEY = "campusdash.session";

export function session() {
    return JSON.parse(sessionStorage.getItem(KEY) || "null");   // { token, user }
}

export function saveSession(value) {
    if (value) sessionStorage.setItem(KEY, JSON.stringify(value));
    else sessionStorage.removeItem(KEY);
}

export const user = () => session()?.user;

/** One call. Returns the JSON body, or throws an Error with the message, status and code of the service. */
export async function api(method, path, body) {
    const headers = {};
    const token = session()?.token;
    if (token) headers.Authorization = "Bearer " + token;
    if (body !== undefined) headers["Content-Type"] = "application/json";

    let response;
    try {
        response = await fetch("/api" + path, {
            method, headers, cache: "no-store",
            body: body === undefined ? undefined : JSON.stringify(body)
        });
    } catch {
        throw new Error("CampusDash cannot be reached. Check that it is running, then try again.");
    }
    const text = await response.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { /* not JSON */ }
    if (response.ok) return data;

    // Expired or invalid token: back to the login page
    if (response.status === 401 && token && !path.startsWith("/auth/")) {
        saveSession(null);
        window.dispatchEvent(new CustomEvent("session-ended", { detail: "Your login has expired. Please log in again." }));
    }
    const error = new Error(data?.message || `The request failed (${response.status}).`);
    error.status = response.status;
    error.code = data?.code;
    // order-service names the order whose payment is still open; the customer can retry it (UC-04)
    if (/^(Payment result uncertain|Resolve pending payment)/.test(error.message)) {
        error.unpaidOrder = Number(error.message.match(/order (\d+)/)?.[1]) || null;
    }
    throw error;
}

export const get = path => api("GET", path);
export const post = (path, body) => api("POST", path, body);
export const put = (path, body) => api("PUT", path, body);
export const patch = (path, body) => api("PATCH", path, body);
export const del = path => api("DELETE", path);

/** id -> object, for showing names instead of numbers. */
export const byId = list => new Map(list.map(entry => [entry.id, entry]));
