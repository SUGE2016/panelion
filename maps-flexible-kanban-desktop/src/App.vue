<script setup lang="ts">
import { onMounted, reactive, ref } from "vue";
import { invoke } from "@tauri-apps/api/core";

type DesktopConfig = {
  homeUrl: string;
  appId: string;
  pageId: string;
  appName: string;
  openBoard: boolean;
};

type BoardNotice = {
  ok: boolean;
  title: string;
  detail: string;
};

type Notice = {
  tone: "wait" | "ok" | "bad";
  title: string;
  detail: string;
};

const config = reactive<DesktopConfig>({
  homeUrl: "http://127.0.0.1/",
  appId: "",
  pageId: "",
  appName: "",
  openBoard: true,
});
const notice = ref<Notice | null>(null);

function readError(error: unknown) {
  if (typeof error === "string") return error.replace(/^Error:\s*/, "");
  if (error && typeof error === "object" && "message" in error) {
    return String((error as { message: unknown }).message).replace(/^Error:\s*/, "");
  }
  const text = String(error).replace(/^Error:\s*/, "");
  return text === "[object Object]" ? "看板没有打开" : text;
}

async function refresh() {
  Object.assign(config, await invoke<DesktopConfig>("get_config"));
}

async function save() {
  await invoke("save_config", { config: { ...config } });
  notice.value = { tone: "ok", title: "配置已保存", detail: "" };
}

async function useOpenPage() {
  notice.value = { tone: "wait", title: "正在读取看板", detail: "请先在看板里打开要开机进入的那一页。" };
  try {
    await invoke("use_open_page");
    await new Promise((resolve) => setTimeout(resolve, 300));
    await refresh();
    if (!config.appId || !config.pageId) {
      notice.value = { tone: "bad", title: "没有读到页面", detail: "先登录并打开目标页面，再点一次。" };
      return;
    }
    notice.value = {
      tone: "ok",
      title: "已记住这一页",
      detail: config.appName || "登录后会进入刚才打开的页面。",
    };
  } catch (error) {
    notice.value = { tone: "bad", title: "没有读到页面", detail: readError(error) };
  }
}

async function openKanban() {
  notice.value = { tone: "wait", title: "正在打开看板", detail: "正在连接看板服务，请稍候。" };
  try {
    await invoke("save_config", { config: { ...config } });
    const result = await invoke<BoardNotice>("open_board");
    notice.value = {
      tone: result.ok ? "ok" : "bad",
      title: result.title,
      detail: result.detail,
    };
  } catch (error) {
    notice.value = { tone: "bad", title: "看板没有打开", detail: readError(error) };
  }
}

onMounted(refresh);
</script>

<template>
  <main class="wrap">
    <h1>工位端</h1>
    <p class="hint">启动后打开看板。在看板里打开要进入的页面，再点下面的按钮，不用填写编号。</p>
    <label>看板地址<input v-model="config.homeUrl" placeholder="http://127.0.0.1/" /></label>
    <p class="current" v-if="config.appName">开机进入：{{ config.appName }}</p>
    <p class="current" v-else-if="config.pageId">已记住一个页面</p>
    <button type="button" class="ghost block" @click="useOpenPage">用正在看的页面</button>
    <label class="check"><input type="checkbox" v-model="config.openBoard" />启动时打开看板</label>
    <div class="row">
      <button type="button" class="ghost" @click="save">保存配置</button>
      <button type="button" @click="openKanban">打开看板</button>
    </div>
    <div v-if="notice" class="notice" :data-tone="notice.tone">
      <strong>{{ notice.title }}</strong>
      <p v-if="notice.detail">{{ notice.detail }}</p>
    </div>
  </main>
</template>

<style>
:root {
  font-family: "Segoe UI", sans-serif;
  color: #1f2933;
  background: #f4f6f8;
}
html, body, #app {
  min-height: 100%;
  background: #f4f6f8;
}
body {
  margin: 0;
}
.wrap {
  max-width: 520px;
  margin: 0 auto;
  padding: 24px;
}
h1 {
  margin: 0 0 8px;
  font-size: 22px;
}
.hint {
  color: #52606d;
  font-size: 13px;
}
.notice {
  margin-top: 16px;
  padding: 14px 16px;
  border-radius: 12px;
  background: #eef2f4;
  color: #334047;
}
.notice strong {
  display: block;
  font-size: 15px;
  font-weight: 650;
}
.notice p {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.6;
}
.notice[data-tone="bad"] {
  background: #f8f1e3;
  color: #5c4314;
}
.notice[data-tone="ok"] {
  background: #e7f2ea;
  color: #1e5b34;
}
label {
  display: block;
  margin: 10px 0;
  font-size: 13px;
}
label.check {
  display: flex;
  align-items: center;
  gap: 8px;
}
label.check input {
  width: auto;
  margin: 0;
}
input {
  display: block;
  width: 100%;
  margin-top: 4px;
  box-sizing: border-box;
  padding: 8px 10px;
  border: 1px solid #cbd2d9;
  border-radius: 6px;
}
.row {
  display: flex;
  gap: 8px;
  margin-top: 16px;
}
button {
  border: 0;
  border-radius: 6px;
  padding: 8px 14px;
  background: #2563eb;
  color: #fff;
  cursor: pointer;
}
button.ghost {
  background: #e4e7eb;
  color: #1f2933;
}
button.block {
  width: 100%;
  margin-top: 8px;
}
.current {
  margin: 8px 0 0;
  font-size: 14px;
}
</style>
