import { defaultEmbed, normalizeEmbed } from "./pageEmbed";

const KEY = "kanban.shellEmbeds";

export function blankShellEmbed() {
  return {
    id: "",
    name: "",
    icon: "iconfont icon-page",
    visible: true,
    embed: defaultEmbed(),
  };
}

export function readShellEmbeds() {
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

export function writeShellEmbeds(list) {
  localStorage.setItem(KEY, JSON.stringify((list || []).map(normalizeShellEmbed)));
}

export function upsertShellEmbed(item) {
  var next = normalizeShellEmbed(item);
  if (!next.id) next.id = makeEmbedId();
  var list = readShellEmbeds();
  var idx = -1;
  for (var i = 0; i < list.length; i++) {
    if (list[i].id === next.id) {
      idx = i;
      break;
    }
  }
  if (idx >= 0) list.splice(idx, 1, next);
  else list.push(next);
  writeShellEmbeds(list);
  return next;
}

export function removeShellEmbed(id) {
  writeShellEmbeds(readShellEmbeds().filter(function (item) {
    return item.id !== id;
  }));
}

export function shellEmbedPath(id) {
  return "/frame/" + String(id || "");
}

export function shellEmbedNavItems() {
  return readShellEmbeds().map(function (item) {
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

function makeEmbedId() {
  return "e" + Date.now().toString(36);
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
