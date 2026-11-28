const KEY = "kanban.pinnedAppIds";

export function readPinnedAppIds() {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) || "[]");
    return Array.isArray(raw) ? raw.map(String) : [];
  } catch (e) {
    return [];
  }
}

export function writePinnedAppIds(ids) {
  localStorage.setItem(KEY, JSON.stringify(ids.map(String)));
}

export function isAppPinned(id) {
  return readPinnedAppIds().indexOf(String(id)) >= 0;
}

export function togglePinnedApp(id) {
  const key = String(id);
  const ids = readPinnedAppIds();
  const at = ids.indexOf(key);
  if (at >= 0) ids.splice(at, 1);
  else ids.unshift(key);
  writePinnedAppIds(ids);
  return ids;
}

export function sortPinnedApps(list) {
  const pins = readPinnedAppIds();
  return (list || []).slice().sort((a, b) => {
    const pa = pins.indexOf(String(a && a.id));
    const pb = pins.indexOf(String(b && b.id));
    if (pa === -1 && pb === -1) return 0;
    if (pa === -1) return 1;
    if (pb === -1) return -1;
    return pa - pb;
  });
}
