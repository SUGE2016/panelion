export function defaultEmbed() {
  return {
    src: "",
    params: [
      { key: "embed", value: "1" },
    ],
    sandbox: "allow-scripts allow-same-origin allow-forms allow-popups allow-popups-to-escape-sandbox",
    allow: "fullscreen; clipboard-read; clipboard-write",
    referrerpolicy: "no-referrer-when-downgrade",
    allowfullscreen: true,
    loading: "eager",
    name: "",
  };
}

function hasOwn(obj, key) {
  return !!(obj && Object.prototype.hasOwnProperty.call(obj, key));
}

function hasParam(params, key) {
  return (params || []).some((item) => item && item.key === key);
}

export function normalizeEmbed(raw) {
  const src = raw || {};
  const merged = Object.assign(defaultEmbed(), src);
  let params = Array.isArray(src.params)
    ? src.params.slice()
    : Array.isArray(merged.params)
      ? merged.params.slice()
      : [];
  params = params.map((item) => ({
    key: String((item && item.key) || "").trim(),
    value: item && item.value == null ? "" : String(item.value),
  }));

  if (hasOwn(src, "embedQuery") && src.embedQuery && !hasParam(params, "embed")) {
    params.unshift({ key: "embed", value: "1" });
  }

  merged.params = params.filter((item) => item.key);
  delete merged.embedQuery;
  delete merged.tokenKey;
  delete merged.tokenSource;
  return merged;
}

export function embedConfig(page) {
  const opt = (page && page.options) || {};
  return normalizeEmbed(opt.embed || {});
}

function appendParams(src, params) {
  const raw = String(src || "").trim();
  if (!raw) return "";
  const hashIdx = raw.indexOf("#");
  const entries = Object.entries(params || {}).filter(([key]) => key);
  if (!entries.length) return raw;

  const apply = (search) => {
    entries.forEach(([key, value]) => {
      search.set(key, value == null ? "" : String(value));
    });
    return search;
  };

  if (hashIdx >= 0) {
    const before = raw.slice(0, hashIdx);
    const after = raw.slice(hashIdx + 1);
    const qIdx = after.indexOf("?");
    const path = qIdx >= 0 ? after.slice(0, qIdx) : after;
    const search = new URLSearchParams(qIdx >= 0 ? after.slice(qIdx + 1) : "");
    apply(search);
    const qs = search.toString();
    return before + "#" + path + (qs ? "?" + qs : "");
  }

  try {
    const url = new URL(raw, window.location.href);
    apply(url.searchParams);
    return url.toString();
  } catch (e) {
    const sep = raw.includes("?") ? "&" : "?";
    const qs = new URLSearchParams();
    apply(qs);
    return raw + sep + qs.toString();
  }
}

export function buildEmbedSrc(page) {
  const embed = embedConfig(page);
  const params = {};
  (Array.isArray(embed.params) ? embed.params : []).forEach((item) => {
    const key = String(item && item.key || "").trim();
    if (!key) return;
    params[key] = item && item.value == null ? "" : String(item.value);
  });
  return appendParams(embed.src, params);
}

export function embedIframeAttrs(page) {
  const embed = embedConfig(page);
  const attrs = {
    src: buildEmbedSrc(page),
    frameborder: "0",
  };
  if (embed.sandbox) attrs.sandbox = embed.sandbox;
  if (embed.allow) attrs.allow = embed.allow;
  if (embed.referrerpolicy) attrs.referrerpolicy = embed.referrerpolicy;
  if (embed.loading) attrs.loading = embed.loading;
  if (embed.name) attrs.name = embed.name;
  if (embed.allowfullscreen !== false) attrs.allowfullscreen = "allowfullscreen";
  return attrs;
}
