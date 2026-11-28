import { expect } from "chai";
import Drawer from "../../src/components/PdaMessageDrawer.vue";

describe("message state ownership", () => {
  function context(messages, service = async () => {}) {
    const events = [];
    return {
      messageInfo: messages,
      baseUrl: "/example",
      $widget: { service },
      $message: { success() {}, error() {} },
      $emit: (...event) => events.push(event),
      events
    };
  }

  it("emits a cleared list after deletion without replacing the input prop", async () => {
    const messages = [{ id: 1, read: false }];
    const vm = context(messages);
    await Drawer.methods.handleDeleteAll.call(vm);
    expect(vm.messageInfo).to.equal(messages);
    expect(vm.events[0]).to.deep.equal(["update:messageInfo", []]);
    expect(vm.deleteAllMsgLoading).to.equal(false);
  });

  it("emits a copied read message and preserves the parent's original", async () => {
    const messages = [{ id: 1, read: false }, { id: 2, read: false }];
    const vm = context(messages);
    await Drawer.methods.markAsRead.call(vm, messages[0]);
    const updated = vm.events[0][1];
    expect(updated[0]).to.deep.equal({ id: 1, read: true });
    expect(updated[1]).to.equal(messages[1]);
    expect(messages[0].read).to.equal(false);
  });

  it("keeps state and releases loading when the service fails", async () => {
    const vm = context([{ id: 1 }], async () => { throw new Error("offline"); });
    await Drawer.methods.handleDeleteAll.call(vm);
    expect(vm.events).to.have.length(0);
    expect(vm.messageInfo).to.have.length(1);
    expect(vm.deleteAllMsgLoading).to.equal(false);
  });
});
