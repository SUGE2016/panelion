export function defaultIframeConfig() {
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
    background: null,
  };
}

function hasOwn(obj, key) {
  return !!(obj && Object.prototype.hasOwnProperty.call(obj, key));
}

function hasParam(params, key) {
  return (params || []).some(function (item) {
    return item && item.key === key;
  });
}

export function normalizeIframeConfig(raw) {
  var src = raw || {};
  var merged = Object.assign(defaultIframeConfig(), src);
  if (!merged.src && src.ifreamUrl) merged.src = src.ifreamUrl;
  var params = Array.isArray(src.params)
    ? src.params.slice()
    : Array.isArray(merged.params)
      ? merged.params.slice()
      : [];
  params = params.map(function (item) {
    return {
      key: String((item && item.key) || "").trim(),
      value: item && item.value == null ? "" : String(item.value),
    };
  });
  if (hasOwn(src, "embedQuery") && src.embedQuery && !hasParam(params, "embed")) {
    params.unshift({ key: "embed", value: "1" });
  }
  merged.params = params.filter(function (item) {
    return item.key;
  });
  delete merged.mapId;
  delete merged.ifreamUrl;
  delete merged.embedQuery;
  delete merged.tokenKey;
  delete merged.tokenSource;
  return merged;
}

function appendParams(src, params) {
  var raw = String(src || "").trim();
  if (!raw) return "";
  var hashIdx = raw.indexOf("#");
  var entries = Object.entries(params || {}).filter(function (pair) {
    return pair[0];
  });
  if (!entries.length) return raw;

  var apply = function (search) {
    entries.forEach(function (pair) {
      search.set(pair[0], pair[1] == null ? "" : String(pair[1]));
    });
    return search;
  };

  if (hashIdx >= 0) {
    var before = raw.slice(0, hashIdx);
    var after = raw.slice(hashIdx + 1);
    var qIdx = after.indexOf("?");
    var path = qIdx >= 0 ? after.slice(0, qIdx) : after;
    var search = new URLSearchParams(qIdx >= 0 ? after.slice(qIdx + 1) : "");
    apply(search);
    var qs = search.toString();
    return before + "#" + path + (qs ? "?" + qs : "");
  }

  try {
    var url = new URL(raw, window.location.href);
    apply(url.searchParams);
    return url.toString();
  } catch (e) {
    var sep = raw.indexOf("?") >= 0 ? "&" : "?";
    var fallback = new URLSearchParams();
    apply(fallback);
    return raw + sep + fallback.toString();
  }
}

export function buildIframeSrc(config) {
  var embed = normalizeIframeConfig(config);
  var params = {};
  (embed.params || []).forEach(function (item) {
    var key = String((item && item.key) || "").trim();
    if (!key) return;
    params[key] = item && item.value == null ? "" : String(item.value);
  });
  return appendParams(embed.src, params);
}

export function iframeAttrs(config) {
  var embed = normalizeIframeConfig(config);
  var attrs = {
    src: buildIframeSrc(embed),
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
