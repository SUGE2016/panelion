<template>
  <main class="panelion-login" v-if="!autoLoginTriggered">
    <div class="auth-card">
      <div class="auth-brand"><img v-if="loginLogoPath" :src="loginLogoPath" alt="">{{ title }}</div>
      <p v-if="!ready" class="auth-note" role="status">正在连接登录服务…</p>
      <template v-else-if="sso.fault || !showLocalForm">
        <h1>统一登录</h1>
        <p v-if="sso.fault" role="alert">{{ sso.fault }}</p>
        <p v-else class="auth-note">使用组织账号访问 {{ title }}</p>
        <button type="button" class="auth-primary" @click="ssoCtl.goAuthorize()">{{ sso.fault ? "重新连接" : ssoLabel }}</button>
        <div class="auth-row">
          <span v-if="sso.autoJumping && sso.countdown">{{ sso.countdown }} 秒后自动跳转</span>
          <button type="button" v-if="!sso.disableLocalLogin" class="auth-link" @click="ssoCtl.chooseLocal()">使用本地账号</button>
        </div>
      </template>
      <form v-else @submit.prevent="login">
        <h1>{{ sso.enabled ? "本地账号登录" : "登录" }}</h1>
        <label class="auth-field">用户名
          <input v-model="formInfo.name" autocomplete="username" placeholder="用户名" required>
        </label>
        <label class="auth-field">密码
          <input v-model="formInfo.password" autocomplete="current-password" placeholder="密码" type="password" required>
        </label>
        <div class="auth-row">
          <label><input type="checkbox" :checked="autoLoginChecked" @change="toggleAutoLogin"> 保持登录</label>
        </div>
        <button class="auth-primary" :disabled="loading" type="submit">{{ loading ? "正在登录…" : "登录" }}</button>
        <button v-if="sso.enabled" type="button" class="auth-provider" @click="ssoCtl.goAuthorize()">{{ ssoLabel }}</button>
      </form>
      <p class="auth-version"><span v-if="legacyHint">请使用现代浏览器 · </span>{{ version }}</p>
    </div>
  </main>
</template>

<script>
import { mapMutations } from "vuex";
import { productTitle } from "./util/pageTitle";
import { createLoginSso } from "@/utils/createLoginSso";
import { getBuildVersion, isLegacyBrowser } from "@/buildVersion";
import { asyncRouterMap } from "./router";
import {
  isAutoLoginOn,
  setAutoLogin,
  saveKanbanAuth,
  clearKanbanAuth,
  readKanbanAuth,
} from "./util/autoLogin";
import { setPageId, appPath } from "./util/pageSession";

export default {
  data() {
    const ssoCtl = createLoginSso({
      authorizePath: "/flexible-kanban/auth/sso/authorize",
      countdownSec: 5,
      loadConfig: () => this.$api.getSsoConfig(),
      remember: () => this.autoLoginChecked,
      onChange: (state) => {
        Object.assign(this.sso, {
          enabled: state.enabled,
          providerName: state.providerName,
          disableLocalLogin: state.disableLocalLogin,
          autoJumping: state.autoJumping,
          countdown: state.countdown,
          remainRatio: state.remainRatio,
          fault: state.fault || "",
        });
      },
    });
    return {
      title: productTitle(),
      ready: false,
      formInfo: {
        name: "",
        password: "",
      },
      version: "",
      legacyHint: false,
      loading: false,
      isMobile: false,
      loginLogoPath: window._config.loginLogoPath,
      autoLoginChecked: isAutoLoginOn(),
      autoLoginTriggered: false,
      ssoCtl,
      sso: {
        enabled: false,
        providerName: "",
        disableLocalLogin: false,
        autoJumping: false,
        countdown: 30,
        remainRatio: 1,
        fault: "",
      },
    };
  },
  computed: {
    ssoLabel() {
      const name = this.sso.providerName || window._config.ssoProviderName || "组织账号";
      return "通过" + name + "登录";
    },
    showLocalForm() {
      if (this.sso.disableLocalLogin) return false;
      if (!this.sso.enabled) return true;
      return !this.sso.autoJumping;
    },
  },
  methods: {
    ...mapMutations([
      "SET_VIRTUALROUTER_LIST",
    ]),
    routerPath() {
      if (window._config.PDAAPPInfo && this.isMobile) {
        this.SET_VIRTUALROUTER_LIST([]);
        this.$router.push({ path: "/app" });
      } else if (window._config.flexSpecificApp) {
        localStorage.setItem("selectAppInfo", JSON.stringify(window._config.flexSpecificApp.selectAppInfo));
        setPageId(window._config.flexSpecificApp.selectPageId);
        this.$router.push({ path: appPath(window._config.flexSpecificApp.selectPageId) });
      } else {
        this.$router.push({ path: "/apps" });
      }
    },
    applySession(result) {
      if (!result) return;
      const raw = result.access_token || result.token || "";
      const token = /^Bearer /i.test(raw) ? raw : `${result.token_type || "Bearer"} ${raw}`;
      sessionStorage.setItem("token", token);
      sessionStorage.setItem("username", result.username || "");
      sessionStorage.setItem("userId", result.user_id || result.userId || "");
      sessionStorage.setItem("instanceId", sessionStorage.getItem("instanceId") || this.$util.uuid());
      localStorage.setItem("time", new Date());
      setAutoLogin(this.autoLoginChecked);
      if (this.autoLoginChecked) {
        saveKanbanAuth({
          token,
          username: result.username || "",
          userId: result.user_id || result.userId || "",
        });
      } else {
        clearKanbanAuth();
      }
    },
    async afterLogin() {
      this.ssoCtl.stopAutoJump();
      try {
        if (sessionStorage.getItem("userId")) {
          const userRes = await this.$api.getUser();
          if (userRes && userRes.code == 0 && userRes.result) {
            sessionStorage.setItem("username", userRes.result.username || sessionStorage.getItem("username") || "");
            sessionStorage.setItem("userId", userRes.result.user_id || sessionStorage.getItem("userId") || "");
            if (userRes.result.authorities) {
              sessionStorage.setItem("authorities", JSON.stringify(userRes.result.authorities));
            }
          }
        }
      } catch (e) {
        // 权限拉失败仍可进页，菜单按缺省处理
      }
      // hqit 只在「尚无 authorities」时挂动态路由；这里已经写入，必须先挂再跳
      if (this.$router.$addRoutes) {
        this.$router.$addRoutes(asyncRouterMap);
      }
      this.routerPath();
    },
    login() {
      if (this.loading) return;
      if (!this.formInfo.name || !this.formInfo.password) {
        this.$Message.warning("信息不完整");
        return;
      }
      this.loading = true;
      this.$api.loginApi({
        username: this.formInfo.name,
        password: this.formInfo.password,
        remember: this.autoLoginChecked,
      }).then((res) => {
        const { code, message, result } = res;
        if (code == 0) {
          this.applySession(result);
          this.afterLogin();
        } else {
          this.$Message.error(message);
        }
      }).finally(() => {
        this.loading = false;
      });
    },
    init() {
      sessionStorage.setItem("nav", "apps");
    },
    toggleAutoLogin() {
      this.autoLoginChecked = !this.autoLoginChecked;
      setAutoLogin(this.autoLoginChecked);
    },
    checkIsMobile() {
      this.isMobile = window.innerWidth <= 768;
    },
    restoreRemembered() {
      if (!isAutoLoginOn()) return false;
      if (sessionStorage.getItem("token")) {
        this.autoLoginTriggered = true;
        this.routerPath();
        return true;
      }
      const saved = readKanbanAuth();
      if (saved && saved.token) {
        sessionStorage.setItem("token", saved.token);
        sessionStorage.setItem("username", saved.username || "");
        sessionStorage.setItem("userId", saved.userId || "");
        sessionStorage.setItem("instanceId", this.$util.uuid());
        this.autoLoginTriggered = true;
        this.afterLogin();
        return true;
      }
      return false;
    },
    async consumeSsoCallback() {
      const token = this.$route.query.sso_token;
      if (!token) return false;
      this.applySession({
        token,
        token_type: "Bearer",
        user_id: this.$route.query.user_id,
        username: this.$route.query.username,
      });
      await this.$router.replace({ path: "/login", query: {} });
      await this.afterLogin();
      return true;
    },
    handleAutoLogin(payload) {
      if (!isAutoLoginOn() || this.autoLoginTriggered) {
        return;
      }
      if (!payload || !payload.token) {
        if (this.$Message) this.$Message.error("免登录失败：缺少 token");
        return;
      }
      this.applySession(payload);
      sessionStorage.setItem("systemInfo", JSON.stringify(payload.systemInfo || {}));
      this.autoLoginTriggered = true;
      this.ssoCtl.stopAutoJump();
      this.routerPath();
    },
  },
  async created() {
    this.init();
    this.version = getBuildVersion();
    this.legacyHint = isLegacyBrowser();
    this.checkIsMobile();
    window.addEventListener("resize", this.checkIsMobile);
    this.$onClient("auto-login", this.handleAutoLogin);
    if (await this.consumeSsoCallback()) return;
    if (this.restoreRemembered()) return;
    if (this.$route.query.signedOut === "1") this.ssoCtl.chooseLocal();
    await this.ssoCtl.start();
    this.ready = true;
  },
  beforeDestroy() {
    window.removeEventListener("resize", this.checkIsMobile);
    this.ssoCtl.stopAutoJump();
  }
};
</script>

<style src="./assets/panelion-login.css"></style>
