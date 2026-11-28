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
