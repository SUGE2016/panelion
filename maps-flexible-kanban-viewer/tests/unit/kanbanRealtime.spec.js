import { expect } from "chai";
import { createKanbanRealtime } from "@/util/kanbanRealtime";

describe("shared stream recovery", () => {
  const originalFetch = global.fetch;
  const storage = global.sessionStorage;
  const timer = global.setTimeout;
  let client;
  let retry;
  let failed;
  let token;
  beforeEach(() => {
    retry = null;
    failed = [];
    token = "Bearer test";
    global.sessionStorage = { getItem: () => token };
    global.setTimeout = (fn, ms) => {
      if (ms !== 5000) return timer(fn, ms);
      retry = fn;
      return 1;
    };
    client = createKanbanRealtime({ onAuthFailure: status => failed.push(status) });
  });
  afterEach(() => {
    client.disconnect();
    global.sessionStorage = storage;
    global.fetch = originalFetch;
    global.setTimeout = timer;
  });
  const settle = () => new Promise(resolve => timer(resolve, 0));
  const shared = { ok: true, json: () => ({ mode: "shared" }) };
  for (const status of [401, 403]) {
    it("stops retrying after HTTP " + status, async () => {
      global.fetch = async url => url.endsWith("/mode") ? shared : { ok: false, status };
      client.connect();
      await settle();
      expect(failed).to.deep.equal([status]);
      expect(retry).to.equal(null);
    });
  }
  it("retries a transient failure with the current credential", async () => {
    const headers = [];
    global.fetch = async (url, request) => {
      headers.push(request.headers.Authorization);
      return { ok: false, status: headers.length === 1 ? 502 : 401 };
    };
    client.connect();
    await settle();
    token = "Bearer new";
    retry();
    await settle();
    expect(headers).to.deep.equal(["Bearer test", token]);
    expect(failed).to.deep.equal([401]);
  });
});
