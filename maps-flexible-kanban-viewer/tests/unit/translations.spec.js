import { expect } from "chai";
import Vue from "vue";
import { installTranslations } from "../../src/util/translations";

describe("Viewer translations", () => {
  it("reactively switches the existing dictionaries and preserves missing keys", async () => {
    const LocalVue = Vue.extend();
    LocalVue.observable = Vue.observable;
    const i18n = installTranslations(LocalVue, "en");
    const vm = new LocalVue({ render(h) { return h("span", this.$t("cancel")); } }).$mount();
    expect(vm.$el.textContent).to.equal("Cancel");
    i18n.locale = "zh";
    await Vue.nextTick();
    expect(vm.$el.textContent).to.equal("取消");
    expect(vm.$t("missing-key")).to.equal("missing-key");
    vm.$destroy();
  });

  it("interpolates values literally and rejects inherited dictionary and locale keys", () => {
    const LocalVue = Vue.extend();
    LocalVue.observable = Vue.observable;
    const i18n = installTranslations(LocalVue, "en");
    const vm = new LocalVue();
    expect(vm.$t("settingsEmbedDeleteConfirm", { name: "$&<example>" })).to.contain("$&<example>");
    for (const key of ["__proto__", "constructor", "toString"]) {
      i18n.locale = key;
      expect(i18n.locale).to.equal("en");
      expect(vm.$t(key)).to.equal(key);
    }
    vm.$destroy();
  });
});
