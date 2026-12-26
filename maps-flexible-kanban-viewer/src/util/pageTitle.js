export function productTitle() {
  const cfg = typeof window !== "undefined" ? window._config : null;
  const title = String((cfg && cfg.title) || "").trim();
  return !title || ["Flexible Kanban", "柔性看板"].includes(title) ? "Panelion" : title;
}

export function routeDocumentTitle(route) {
  const product = productTitle();
  const page = route && route.meta && route.meta.title;
  return page ? `${page} · ${product}` : product;
}
