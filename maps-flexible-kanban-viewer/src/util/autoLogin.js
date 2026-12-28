import { reportWarning } from "./diagnostics";

const AUTO_LOGIN_KEY = "kanbanAutoLogin";
const AUTH_KEY = "kanbanAuth";

export function isAutoLoginOn() {
  const saved = localStorage.getItem(AUTO_LOGIN_KEY);
  if (saved === "1") return true;
  if (saved === "0") return false;
  return !!(window._config && window._config.autoLogin);
}

export function setAutoLogin(on) {
  localStorage.setItem(AUTO_LOGIN_KEY, on ? "1" : "0");
  if (!on) {
    localStorage.removeItem(AUTH_KEY);
  }
}

export function saveKanbanAuth(payload) {
  localStorage.setItem(AUTH_KEY, JSON.stringify(payload));
}

export function clearKanbanAuth() {
  localStorage.removeItem(AUTH_KEY);
}

export function readKanbanAuth() {
  try {
    return JSON.parse(localStorage.getItem(AUTH_KEY) || "null");
  } catch (e) {
    localStorage.removeItem(AUTH_KEY);
    return null;
  }
}

// Optional deployment hook. Local sign-out must complete even if another session cannot close.
export async function signOut(api, leave) {
  try {
    if (api.logoutApi) await api.logoutApi();
  } catch {
    reportWarning("request");
  }
  await leave();
  const callback = window._config && window._config.onSignedOut;
  if (typeof callback !== "function") return;
  try {
    await callback();
  } catch {
    reportWarning("callback");
  }
}
