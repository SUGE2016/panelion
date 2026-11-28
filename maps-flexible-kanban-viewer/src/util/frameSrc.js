export function pluginHref(base, hash, lang) {
  const path = hash || "/apps";
  const locale = lang || "zh";
  return String(base || "").replace(/\/?$/, "/") + "#" + path + "?embed=1&lang=" + encodeURIComponent(locale);
}

export function pluginOriginOf(base) {
  try {
    return new URL(base, window.location.origin).origin;
  } catch (e) {
    return window.location.origin;
  }
}
