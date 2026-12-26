import { readLocale } from "./locale";
import zh from "../lang/zh";
import en from "../lang/en";

const messages = Object.freeze({ zh, en });
const own = (object, key) => Object.prototype.hasOwnProperty.call(object, key);

export function installTranslations(Vue, initialLocale = readLocale()) {
  const state = Vue.observable({ locale: initialLocale === "zh" ? "zh" : "en" });
  const i18n = {};
  Object.defineProperty(i18n, "locale", {
    get: () => state.locale,
    set: value => { if (value === "zh" || value === "en") state.locale = value; }
  });
  Vue.prototype.$i18n = i18n;
  Vue.prototype.$t = function (key, values = {}) {
    const dictionary = messages[state.locale];
    const text = own(dictionary, key) ? dictionary[key] : String(key);
    return text.replace(/\{(\w+)\}/g, (match, name) =>
      values && own(values, name) ? String(values[name]) : match);
  };
  return i18n;
}
