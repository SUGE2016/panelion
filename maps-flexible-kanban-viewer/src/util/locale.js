const MANUAL_KEY = "kanban.locale";

export function browserLocale() {
  var lang = String(
    (typeof navigator !== "undefined" && (navigator.language || navigator.userLanguage)) || "en"
  ).toLowerCase();
  return lang.indexOf("zh") === 0 ? "zh" : "en";
}

export function readLocale() {
  try {
    var saved = localStorage.getItem(MANUAL_KEY);
    if (saved === "zh" || saved === "en") return saved;
  } catch (e) {}
  return browserLocale();
}

export function rememberLocale(locale) {
  try {
    localStorage.setItem(MANUAL_KEY, locale);
  } catch (e) {}
}

export function syncSessionLocale(locale) {
  try {
    sessionStorage.setItem("language", locale);
  } catch (e) {}
}
