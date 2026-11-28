const KEY = "kanban.pageId";
const LEGACY = "selectpageid";

function store(storageLike) {
  if (storageLike) return storageLike;
  if (typeof localStorage !== "undefined") return localStorage;
  return null;
}

export function getPageId(storageLike) {
  const storage = store(storageLike);
  if (!storage) return "";
  const current = storage.getItem(KEY);
  if (current) return current;
  const legacy = storage.getItem(LEGACY);
  if (!legacy) return "";
  storage.setItem(KEY, legacy);
  storage.removeItem(LEGACY);
  return legacy;
}

export function appPath(pageId) {
  const id = String(pageId || "").trim();
  return id ? "/app/" + id : "/apps";
}

export function setPageId(id, storageLike) {
  const storage = store(storageLike);
  if (!storage) return;
  const value = id == null ? "" : String(id);
  if (!value) {
    storage.removeItem(KEY);
    storage.removeItem(LEGACY);
    return;
  }
  storage.setItem(KEY, value);
  storage.removeItem(LEGACY);
}
