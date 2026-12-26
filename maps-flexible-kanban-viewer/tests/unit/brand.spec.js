import { expect } from "chai";
import { productTitle, routeDocumentTitle } from "../../src/util/pageTitle";
import { createLoginSso } from "../../src/utils/createLoginSso";

describe("Panelion login and navigation", () => {
  it("uses the product name on pages and keeps deployment-specific titles", () => {
    const config = window._config;
    try {
      for (const title of ["", "Flexible Kanban", "柔性看板"]) {
        window._config = { title };
        expect(routeDocumentTitle({ meta: { title: "登录" } })).to.equal("登录 · Panelion");
      }
      window._config = { title: "Factory A" };
      expect(productTitle()).to.equal("Factory A");
    } finally {
      window._config = config;
    }
  });

  it("keeps the configured provider name when switching to local login", async () => {
    const sso = createLoginSso({ loadConfig: async () => ({ result: { enabled: true, providerName: " HQIT " } }) });
    await sso.start();
    sso.chooseLocal();
    expect(sso.state.providerName).to.equal("HQIT");
  });

  it("keeps SSO available after explicit logout without redirecting immediately", async () => {
    const sso = createLoginSso({ loadConfig: async () => ({ result: { enabled: true } }) });
    sso.chooseLocal();
    await sso.start();
    expect(sso.state.enabled).to.equal(true);
    expect(sso.state.autoJumping).to.equal(false);
  });
});
