export function productTitle() {
  const cfg = typeof window !== "undefined" ? window._config : null;
  return (cfg && (cfg.title || cfg.logoTitle)) || "柔性看板";
}

export function routeDocumentTitle(route) {
  const product = productTitle();
  const page = route && route.meta && route.meta.title;
  return page ? `${page} · ${product}` : product;
}
