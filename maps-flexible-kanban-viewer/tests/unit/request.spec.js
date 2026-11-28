import { expect } from "chai";
import { applyAuthHeader, readBlobResponse, rejectRequest } from "../../src/api/requestBoundary";

describe("request authentication and rejection", () => {
  it("includes the admin token on registration", () => {
    const config = applyAuthHeader({ url: "/flexible-kanban/auth/register", headers: {} }, "Bearer test");
    expect(config.headers.Authorization).to.equal("Bearer test");
  });
  it("removes stale authorization from public login requests", () => {
    const config = applyAuthHeader({ url: "/flexible-kanban/auth/login", headers: { Authorization: "old" } }, "test");
    expect(config.headers).not.to.have.property("Authorization");
  });
  it("propagates request errors to the caller", async () => {
    const failure = new Error("request failed");
    let received;
    try { await rejectRequest(failure, () => {}); }
    catch (error) { received = error; }
    expect(received).to.equal(failure);
  });
});

describe("blob download responses", () => {
  let originalReader;
  beforeEach(() => {
    originalReader = global.FileReader;
    global.FileReader = window.FileReader;
  });
  afterEach(() => { global.FileReader = originalReader; });
  it("preserves the original file response", async () => {
    const response = { config: { responseType: "blob" }, data: new Blob(["source"], { type: "application/octet-stream" }) };
    expect(await readBlobResponse(response)).to.equal(response);
  });
  it("rejects a JSON business error instead of downloading it as a file", async () => {
    const response = { config: { responseType: "blob" }, data: new Blob([JSON.stringify({ code: -1, message: "file missing" })], { type: "application/json" }) };
    let failure;
    try { await readBlobResponse(response); }
    catch (error) { failure = error; }
    expect(failure).to.be.instanceOf(Error);
    expect(failure.message).to.equal("file missing");
  });
});
