<template>
  <div class="login" v-if="!autoLoginTriggered">
    <!-- ipad屏幕 -->
    <div v-if="isMobile" class="top">
      <p class="logo">
        <img :src="loginLogoPath" alt="">
      </p>
      <div class="logo-right">
        <p class="right-title">{{ title }}</p>
        <p class="right-version">{{ version }}</p>
      </div>
    </div>
    <div class="box-frame" :style="boxFrameStyle">
    <div class="box" :style="boxScaleStyle">
      <!-- PC端显示的左侧内容 -->
      <div class="box-left" v-if="!isMobile">
        <p class="logo">
          <span :class="{ 'virtual-logo': loginLogoPath ? false : true }" style="display:flex">
            <img :src="loginLogoPath" alt="" v-if="loginLogoPath">
          </span>
          <span></span>
          <span>{{ logoTitle }}</span>
        </p>
        <div class="intro">
          <h1 class="title">{{ title }}</h1>
          <p class="describe">实时更新-简单交互-快速便捷</p>
        </div>
      </div>
      <!-- 右侧登录表单 -->
      <div class="box-right">
        <div class="right-head">
          <h2>登录</h2>
          <button
            v-if="sso.enabled && showLocalForm"
            type="button"
            class="auth-corner"
            @click="ssoCtl.goAuthorize()"
          >
            <img src="./assets/img/logo.png" alt="">
            <span>统一登录</span>
          </button>
        </div>
        <div v-if="sso.fault" class="sso-fault" role="alert">
          <h2>暂时进不了统一登录</h2>
          <p>{{ sso.fault }}</p>
          <button type="button" class="sso-retry" @click="ssoCtl.goAuthorize()">重试</button>
          <button
            v-if="!sso.disableLocalLogin"
            type="button"
            class="other-way"
            @click="ssoCtl.chooseLocal()"
          >
            改用本机账号
          </button>
        </div>
        <div v-else-if="sso.enabled && sso.autoJumping" class="sso-wait">
          <button type="button" class="sso-orb" @click="ssoCtl.goAuthorize()">
            <svg class="sso-ring" viewBox="0 0 120 120" aria-hidden="true">
              <circle class="sso-ring-track" cx="60" cy="60" r="54" />
              <circle
                class="sso-ring-progress"
                cx="60"
                cy="60"
                r="54"
                :stroke-dasharray="ringLen"
                :stroke-dashoffset="ringDash"
              />
            </svg>
            <img class="sso-logo" src="./assets/img/logo.png" alt="统一登录">
          </button>
          <p class="sso-hint">{{ sso.countdown }} 秒后前往统一登录，点击圆环立即跳转</p>
          <button
            v-if="!sso.disableLocalLogin"
            type="button"
            class="other-way"
            @click="ssoCtl.chooseLocal()"
          >
            取消自动跳转
          </button>
        </div>
        <template v-if="showLocalForm">
          <el-form class="box-right-form" label-position="top" :hide-required-asterisk="true" :model="formInfo">
            <el-form-item label="用户名">
              <el-input class="name" v-model="formInfo.name" placeholder="用户名"></el-input>
            </el-form-item>
            <el-form-item label="密码">
              <el-input class="password" v-model="formInfo.password" type="password" placeholder="密码" @keyup.enter.native="login"></el-input>
            </el-form-item>
            <el-form-item class="auto-login-item">
              <label class="auto-login-switch">
                <span class="auto-login-label">自动登录</span>
                <button
                  type="button"
                  class="pill-switch"
                  role="switch"
                  :aria-checked="autoLoginChecked ? 'true' : 'false'"
                  :class="{ on: autoLoginChecked }"
                  @click="toggleAutoLogin"
                >
                  <span class="pill-knob"></span>
                </button>
              </label>
            </el-form-item>
          </el-form>
          <el-button :loading="loading" @click="login" class="button">登录</el-button>
        </template>
        <p class="bottom-mobile" v-if="isMobile">
          <span v-if="legacyHint">请使用现代浏览器 · </span>
          <span>{{ version }}</span>
        </p>
        <p class="bottom" v-else>
          <span v-if="legacyHint">请使用现代浏览器 · </span>
          <span>{{ version }}</span>
        </p>
      </div>
    </div>
    </div>
    <p class="book" v-if="isMobile"></p>
  </div>
</template>

<script>
import { mapMutations } from "vuex";
import { createLoginSso, RING_LEN, ringOffset } from "@/utils/createLoginSso";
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
      countdownSec: 30,
      loadConfig: () => this.$api.getSsoConfig(),
      remember: () => this.autoLoginChecked,
      onChange: (state) => {
        Object.assign(this.sso, {
          enabled: state.enabled,
          disableLocalLogin: state.disableLocalLogin,
          autoJumping: state.autoJumping,
          countdown: state.countdown,
          remainRatio: state.remainRatio,
          fault: state.fault || "",
        });
      },
    });
    return {
      title: null,
      logoTitle: null,
      formInfo: {
        name: "",
        password: "",
      },
      version: "",
      legacyHint: false,
      loading: false,
      isMobile: false,
      loginScale: 1,
      loginCardW: 1167,
      loginCardH: 686,
      loginLogoPath: window._config.loginLogoPath,
      autoLoginChecked: isAutoLoginOn(),
      autoLoginTriggered: false,
      ringLen: RING_LEN,
      ssoCtl,
      sso: {
        enabled: false,
        disableLocalLogin: false,
        autoJumping: false,
        countdown: 30,
        remainRatio: 1,
        fault: "",
      },
    };
  },
  computed: {
    showLocalForm() {
      if (this.sso.disableLocalLogin) return false;
      if (!this.sso.enabled) return true;
      return !this.sso.autoJumping;
    },
    ringDash() {
      return ringOffset(this.sso.remainRatio);
    },
    boxFrameStyle() {
      if (this.isMobile) return null;
      return {
        width: Math.round(this.loginCardW * this.loginScale) + "px",
        height: Math.round(this.loginCardH * this.loginScale) + "px",
      };
    },
    boxScaleStyle() {
      if (this.isMobile || this.loginScale === 1) return null;
      return { transform: "scale(" + this.loginScale + ")" };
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
    loginCardSize() {
      const root = 192 * Math.min(Math.max(window.innerWidth, 1080) / 1920, 2);
      return {
        w: (1167 / 192) * root,
        h: (686 / 192) * root,
      };
    },
    checkIsMobile() {
      this.isMobile = window.innerWidth <= 768;
      if (this.isMobile) {
        this.loginScale = 1;
        return;
      }
      const pad = 40;
      const size = this.loginCardSize();
      this.loginCardW = size.w;
      this.loginCardH = size.h;
      this.loginScale = Math.min(
        1,
        (window.innerWidth - pad) / size.w,
        (window.innerHeight - pad) / size.h
      );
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
    this.title = window._config.title;
    this.logoTitle = window._config.logoTitle;
    this.checkIsMobile();
    window.addEventListener("resize", this.checkIsMobile);
    this.$onClient("auto-login", this.handleAutoLogin);
    if (await this.consumeSsoCallback()) return;
    if (this.restoreRemembered()) return;
    await this.ssoCtl.start();
  },
  beforeDestroy() {
    window.removeEventListener("resize", this.checkIsMobile);
    this.ssoCtl.stopAutoJump();
  }
};
</script>
<style lang="scss" scoped>
.login {
  ::v-deep {
    .el-button {
      color: #909399;
      width: 50%;
      font-size: 18px;
      letter-spacing: 2px;
    }
  }
}
</style>

<style lang="scss" scoped>
.virtual-logo {
  width: 56px;
  height: 56px;
  background: #fff;
  border-radius: 50%;
}

.login {
  background-image: linear-gradient(135deg, #10243a, #193b57);
  background-size: cover;
  background-color: #183560;
  width: 100%;
  height: 100%;
  max-height: 100vh;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;

  .box-frame {
    flex: none;
    overflow: hidden;
    box-shadow: 0 18px 60px rgba(4, 10, 22, 0.45);
  }

  .box {
    transform-origin: top left;
    background-color: #fff;
    width: 1167px;
    height: 686px;
    display: flex;

    .box-left {
      width: 50%;
      height: 100%;
      background-size: cover;
      background-image: linear-gradient(135deg, #10243a, #193b57);
      color: #081D3B;

      .logo {
        padding: 24px 40px;
        display: flex;
        align-items: center;

        img {
          width: 48px;
          height: 48px;
        }

        span {
          font-size: 20px;
          margin-left: 12px;
          line-height: 1.3;
        }
      }

      .intro {
        padding: 40px 48px 0;
        text-align: left;
      }

      .title {
        margin: 0;
        max-width: 8.2em;
        font-size: 36px;
        line-height: 1.25;
        font-weight: 600;
      }

      .describe {
        margin: 16px 0 0;
        font-size: 15px;
        line-height: 1.6;
        color: #5b6d86;
      }
    }

    .box-right {
      position: relative;
      width: 50%;
      height: 100%;
      text-align: left;
      padding: 64px 64px 48px;
      color: #081D3B;

      .right-head {
        display: flex;
        align-items: flex-start;
        justify-content: space-between;
        gap: 16px;
        margin: 0 0 28px;
      }

      h2 {
        margin: 0;
        font-size: 40px;
        line-height: 1.2;
        font-weight: 700;
      }

      .auth-corner {
        display: inline-flex;
        flex-direction: column;
        align-items: center;
        gap: 6PX;
        padding: 0;
        border: 0;
        background: none;
        color: #5b6d86;
        cursor: pointer;
        line-height: 1.3;
        flex: none;
      }

      .auth-corner img {
        width: 36PX;
        height: 36PX;
        object-fit: contain;
      }

      .auth-corner span {
        font-size: 12px;
        letter-spacing: 0.02em;
      }

      .auth-corner:hover {
        color: #364A68;
      }

      .box-right-form {
        ::v-deep {
          .el-form-item__label {
            font-size: 16px;
            line-height: 24px;
            color: #364A68;
            padding: 0 0 8px;
          }

          .el-form-item {
            margin-bottom: 16px !important;
          }

          .el-input__inner {
            height: 52px !important;
            line-height: 52px;
            font-size: 16px;
            border: 1px solid #CAD5E5 !important;
            border-radius: 2px;
          }

          .el-input__inner:focus {
            border-color: #364A68 !important;
          }
        }
      }

      .auto-login-item {
        margin-top: 4px;
        margin-bottom: 0 !important;
      }

      .auto-login-switch {
        display: inline-flex;
        align-items: center;
        gap: 12PX;
        cursor: pointer;
        user-select: none;
      }

      .auto-login-label {
        font-size: 16px;
        color: #364A68;
        line-height: 1;
      }

      .pill-switch {
        position: relative;
        width: 44PX;
        height: 24PX;
        padding: 0;
        border: 0;
        border-radius: 999PX;
        background: #CAD5E5;
        cursor: pointer;
        transition: background 0.2s ease;
      }

      .pill-switch.on {
        background: #364A68;
      }

      .pill-knob {
        position: absolute;
        top: 2PX;
        left: 2PX;
        width: 20PX;
        height: 20PX;
        border-radius: 50%;
        background: #fff;
        box-shadow: 0 1PX 2PX rgba(8, 29, 59, 0.2);
        transition: transform 0.2s ease;
      }

      .pill-switch.on .pill-knob {
        transform: translateX(20PX);
      }

      .button {
        width: 100%;
        background-color: #364A68;
        font-size: 17px;
        letter-spacing: 0.04em;
        height: 52px;
        color: #fff;
        margin-top: 20px;
        border: 0;
        border-radius: 3px;
      }

      .button:hover,
      .button:focus {
        background-color: #2c3d56;
        border: 0;
      }

    }

    .sso-fault {
      margin: 8px 0 12px;
    }

    .sso-fault h2 {
      margin: 0;
      font-size: 20px;
      line-height: 1.4;
      color: #081d3b;
    }

    .sso-fault p {
      margin: 8px 0 0;
      font-size: 14px;
      line-height: 1.6;
      color: #5b6d86;
    }

    .sso-retry {
      margin-top: 16px;
      height: 36px;
      padding: 0 16px;
      border: 0;
      border-radius: 6px;
      background: #364a68;
      color: #fff;
      font-size: 14px;
      cursor: pointer;
    }

    .sso-wait {
      margin: 8px 0 4px;
      text-align: center;
    }

    .sso-orb {
      position: relative;
      width: 132px;
      height: 132px;
      border: 0;
      padding: 0;
      background: transparent;
      cursor: pointer;
    }

    .sso-ring {
      position: absolute;
      inset: 0;
      transform: rotate(-90deg);
    }

    .sso-ring-track,
    .sso-ring-progress {
      fill: none;
      stroke-width: 5;
    }

    .sso-ring-track {
      stroke: #d5deea;
    }

    .sso-ring-progress {
      stroke: #364a68;
      stroke-linecap: round;
    }

    .sso-logo {
      position: absolute;
      top: 50%;
      left: 50%;
      width: 56px;
      height: 56px;
      object-fit: contain;
      transform: translate(-50%, -50%);
    }

    .sso-hint {
      margin: 16px 0 0;
      font-size: 13px;
      color: #5b6d86;
      line-height: 1.5;
    }

    .other-way {
      margin-top: 18px;
      border: 0;
      background: none;
      color: #2f4a6d;
      font-size: 15px;
      cursor: pointer;
      text-decoration: underline;
    }

    .bottom {
      color: #9aabbd;
      text-align: center;
      width: 100%;
      position: absolute;
      bottom: 16px;
      left: 0;
      font-size: 13px;
      line-height: 1.4;
    }

    .bottom-mobile {
      color: #9aabbd;
      text-align: center;
      width: 100%;
      font-size: 13px;
    }
  }
}

// 与 isMobile（≤768）对齐
@media (max-width: 768px) {

  .login {
    overflow: auto;
    display: flex;
    flex-direction: column;
    justify-content: flex-start;
    align-items: center;
    padding: 8PX 0 24PX;
    background-image: linear-gradient(135deg, #10243a, #193b57);

    .top {
      height: 43PX;
      width: auto;
      max-width: calc(100% - 32PX);
      min-width: 0;
      margin-top: 20PX;
      display: flex;
      color: #fff;

      .logo {
        box-sizing: border-box;
        width: 43PX;
        height: 43PX;
        padding: 6PX;
        margin: 0;
        border-radius: 10PX;
        background: #fff;

        img {
          display: block;
          width: 100%;
          height: 100%;
          object-fit: contain;
        }
      }

      .logo-right {
        display: flex;
        flex-direction: column;
        justify-content: center;
        margin-left: 15PX;
        text-align: left;

        .right-title {
          font-size: 18PX;
          line-height: 18PX;
          font-weight: bold;
        }

        .right-version {
          font-size: 12PX;
          color: #95AAC9;
        }
      }
    }

    .box-frame {
      width: 92%;
      max-width: 480PX;
      margin: 20PX 0;
    }

    .box {
      width: 100%;
      min-width: 0;
      height: auto;
      flex-direction: column;
      transform: none !important;

      .box-right {
        width: 100%;
        height: auto;
        padding: 28PX 22PX 20PX;


        .right-head {
          margin-bottom: 16PX;
        }

        h2 {
          font-size: 28px;
          margin-bottom: 0;
        }

        .auth-corner img {
          width: 32PX;
          height: 32PX;
        }

        .box-right-form {
          ::v-deep {
            .el-form-item__label {
              color: #364A68;
              font-size: 15px;
              line-height: 22px;
              padding: 0 0 6PX;
            }

            .el-form-item {
              margin-bottom: 14PX !important;
            }

            .el-input__inner {
              height: 48PX !important;
              line-height: 48PX;
              font-size: 15px;
              padding-left: 12PX;
            }
          }
        }

        .button {
          font-size: 16px;
          height: 48PX !important;
          margin-top: 16PX;
        }

        .bottom-mobile {
          font-size: 13px;
          margin: 16PX 0 4PX;
        }
      }
    }

    .book {
      display: none;
    }
  }
}

@media (max-width: 768px) and (max-height: 640px) {
  .login {
    .top {
      margin-top: 10PX;
    }

    .box-frame {
      margin: 8PX 0;
    }

    .box .box-right {
      padding: 20PX 18PX 12PX;

      h2 {
        font-size: 24px;
        margin-bottom: 12PX;
      }

      .button {
        margin-top: 12PX;
      }

      .bottom-mobile {
        margin: 10PX 0 0;
      }
    }
  }
}
</style>
