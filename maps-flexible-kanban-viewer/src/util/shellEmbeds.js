import { defaultEmbed, normalizeEmbed } from "./pageEmbed";

const KEY = "kanban.shellEmbeds";

export function blankShellEmbed() {
  return {
    id: "",
    appId: "",
    name: "",
    icon: "iconfont icon-page",
    visible: true,
    embed: defaultEmbed(),
  };
}

export function readLegacyShellEmbeds() {
  var parsed = [];
  try {
    parsed = JSON.parse(localStorage.getItem(KEY) || "[]") || [];
  } catch (e) {
    parsed = [];
  }
  if (!Array.isArray(parsed)) return [];
  return parsed.map(normalizeShellEmbed).filter(function (item) {
    return item && item.id;
  });
}

export function shellEmbedPath(id) {
  return "/frame/" + String(id || "");
}

export function shellEmbedNavItems(items) {
  return items.map(function (item) {
    return {
      icon: item.icon || "iconfont icon-page",
      path: shellEmbedPath(item.id),
      name: "embed:" + item.id,
      label: item.name,
      authority: "",
      host: "embed",
      embedId: item.id,
      visible: item.visible !== false,
      isShow: false,
    };
  });
}

function normalizeShellEmbed(raw) {
  var src = raw || {};
  return {
    id: String(src.id || "").trim(),
    name: String(src.name || "").trim(),
    icon: String(src.icon || "iconfont icon-page").trim() || "iconfont icon-page",
    visible: src.visible !== false,
    embed: normalizeEmbed(src.embed || {}),
  };
}
