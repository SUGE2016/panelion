const KEY = "kanban.createMenus";
const CREATE_NAMES = ["appEditor", "theme"];
const EXTRA_NAMES = ["manage"];
const NAMES = CREATE_NAMES.concat(EXTRA_NAMES);

export function readCreateMenus() {
  var parsed = {};
  try {
    parsed = JSON.parse(localStorage.getItem(KEY) || "{}") || {};
  } catch (e) {
    parsed = {};
  }
  var flags = {};
  NAMES.forEach(function (name) {
    flags[name] = parsed[name] !== false;
  });
  return flags;
}

export function writeCreateMenus(flags) {
  localStorage.setItem(KEY, JSON.stringify(flags));
}

export function isCreateMenu(name) {
  return CREATE_NAMES.indexOf(name) >= 0;
}

export function isOptionalMenu(name) {
  return NAMES.indexOf(name) >= 0;
}
