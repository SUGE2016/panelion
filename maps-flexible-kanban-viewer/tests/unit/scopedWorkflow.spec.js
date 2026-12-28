import { expect } from "chai";
import { matchesDelivery, matchesReply } from "@/util/scopedWorkflow";

describe("scoped workflow result routing", () => {
  const expected = { executionId: "run", subscriptionId: "tab-a", appId: "app", pageId: "page" };
  const frame = () => ({ executionId: "run", subscriptionId: "tab-a", target: { appId: "app", pageId: "page" }, result: { sequence: 1 } });
  it("accepts only a new result from the exact execution, subscription, App and Page", () => {
    expect(matchesReply(frame(), expected, 0)).to.equal(true);
    for (const key of ["executionId", "subscriptionId"]) {
      const other = frame(); other[key] = "other";
      expect(matchesReply(other, expected, 0)).to.equal(false);
    }
    for (const key of ["appId", "pageId"]) {
      const other = frame(); other.target[key] = "other";
      expect(matchesReply(other, expected, 0)).to.equal(false);
    }
  });
  it("binds passive deliveries to one published page and a strictly increasing offset", () => {
    const sub = { appId: "app", pageId: "page", revision: "3" };
    const item = { offset: 2, target: sub, result: { output: "calculated" } };
    expect(matchesDelivery(item, sub, 1)).to.equal(true);
    expect(matchesDelivery(item, sub, 2)).to.equal(false);
    for (const key of Object.keys(sub)) {
      expect(matchesDelivery(item, { ...sub, [key]: "other" }, 0)).to.equal(false);
    }
  });
  it("drops duplicate, older and malformed results", () => {
    expect(matchesReply(frame(), expected, 1)).to.equal(false);
    expect(matchesReply(frame(), expected, 2)).to.equal(false);
    expect(matchesReply(null, expected, 0)).to.equal(false);
    const invalid = frame(); invalid.result.sequence = "1";
    expect(matchesReply(invalid, expected, 0)).to.equal(false);
  });
});
