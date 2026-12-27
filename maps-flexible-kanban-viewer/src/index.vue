<template>
  <div class="index" :class="{ 'is-app-canvas': canvasNavCollapsed }">
    <!-- ipad模型下的 -->
    <div id="nav" class="nav nav-compact" v-if="isMobile">
      <div class="top">
        <div class="top-left" role="link" tabindex="0" @click="goHome" @keydown.enter.prevent="goHome">
          <p class="logo">
            <img :src="menuLogoPath" alt="">
          </p>
          <div class="logo-right">
            <p class="right-title">{{ title }}</p>
            <p class="right-version">{{ version }}</p>
          </div>
        </div>
        <div class="top-right">
          <el-dropdown
            v-if="shownNavItems.length"
            trigger="click"
            placement="bottom-end"
            class="nav-more-mobile"
            @command="onOverflowNav"
          >
            <button type="button" class="nav-more-btn" :title="$t('more')">
              <i class="el-icon-menu"></i>
              <span>{{ $t("more") }}</span>
            </button>
            <el-dropdown-menu slot="dropdown" class="nav-more-popper">
              <el-dropdown-item
                v-for="item in shownNavItems"
                :key="item.name"
                :command="item.name"
              >
                <i :class="item.icon"></i>
                <span>{{ navLabel(item) }}</span>
              </el-dropdown-item>
            </el-dropdown-menu>
          </el-dropdown>
          <p class="top-refresh" @click="changeLan" :title="$t('lan')" :aria-label="$t('lan')">
            <span class="lan-mark">{{ lanMark }}</span>
          </p>
          <el-badge :value="unreadMessagesCount" :max="99" class="message-dot" :hidden="messageReminder">
            <p class="top-refresh" @click="showMessageInfo">
              <i class="el-icon-message-solid"></i>
            </p>
          </el-badge>
          <p class="refresh-icon top-refresh" @click="handelRefresh">
            <i class="el-icon-refresh-left"></i>
          </p>
        </div>
      </div>
    </div>
    <!-- 导航栏 -->
    <div
      class="nav"
      id="nav"
      v-else
      :class="{ 'is-open': canvasNavOpen }"
      @mouseenter="keepCanvasNav"
      @mouseleave="scheduleCloseCanvasNav"
    >
      <div class="left" role="link" tabindex="0" @click="goHome" @keydown.enter.prevent="goHome">
        <div class="logo">
          <span :class="{ 'virtual-logo': menuLogoPath ? false : true }" style="display:flex">
            <img :src="menuLogoPath" alt="" v-if="menuLogoPath" />
          </span>
        </div>
        <div class="box">
          <div class="name">
            <span class="name-live">{{ title }}</span>
          </div>
          <div class="version"><span>{{ version }}</span>
          </div>
        </div>
      </div>

      <div class="center" ref="navCenter">
        <div class="center-measure" ref="navMeasure" aria-hidden="true">
          <div class="item_box" v-for="item in shownNavItems" :key="'m-' + item.name">
            <div class="item">
              <div class="navicon">
                <i :class="item.icon"></i>
                <div class="text">{{ navLabel(item) }}</div>
              </div>
            </div>
          </div>
        </div>
        <div class="item_box" v-for="item in visibleNavItems" :key="item.name">
          <div :class="current == item.name ? 'item item_hover' : 'item'" @click="click(item)" :title="navLabel(item)">
            <div class="navicon">
              <i :class="item.icon"></i>
              <div class="text">{{ navLabel(item) }}</div>
            </div>
            <span :style="current == item.name ? 'opacity:1' : ''"> </span>
          </div>
        </div>
      </div>

      <div class="right">
        <div class="nav-tools">
          <el-dropdown
            v-if="overflowNavItems.length"
            trigger="click"
            placement="bottom-end"
            class="nav-more-tool"
            @command="onOverflowNav"
          >
            <button
              type="button"
              class="nav-more-btn"
              :class="{ 'is-active': overflowNavActive }"
              :title="$t('more')"
            >
              <i class="el-icon-menu"></i>
              <span>{{ $t("more") }}</span>
            </button>
            <el-dropdown-menu slot="dropdown" class="nav-more-popper">
              <el-dropdown-item
                v-for="item in overflowNavItems"
                :key="item.name"
                :command="item.name"
              >
                <i :class="item.icon"></i>
                <span>{{ navLabel(item) }}</span>
              </el-dropdown-item>
            </el-dropdown-menu>
          </el-dropdown>
          <button type="button" class="top-refresh" @click="changeLan" :title="$t('lan')" :aria-label="$t('lan')">
            <span class="lan-mark">{{ lanMark }}</span>
          </button>
          <el-badge :value="unreadMessagesCount" :max="99" class="message-dot" :hidden="messageReminder">
            <p class="top-refresh" @click="showMessageInfo">
              <i class="el-icon-message-solid"></i>
            </p>
          </el-badge>
          <button type="button" class="top-logout" v-show="!navHang" ref="topLogout" @click="logout">{{ $t('logout') }}</button>
        </div>
        <div class="user-island" v-show="!navHang" ref="userIsland">
          <div class="user">
            <p class="p1" :title="username">{{ username }}</p>
          </div>
          <div class="avater">
            <p>{{ this.name }}</p>
          </div>
        </div>
      </div>
    </div>
    <div
      v-if="canvasNavCollapsed && !canvasNavOpen"
      class="nav-hotzone"
      @mouseenter="openCanvasNav"
      @mouseleave="scheduleCloseCanvasNav"
    >
      <button
        type="button"
        class="nav-orb"
        :title="$t('navRevealHint')"
        :aria-label="$t('navRevealHint')"
        @click="openCanvasNav"
      >{{ $t("navReveal") }}</button>
    </div>
    <div class="nav-bottom" v-if="isMobile || navHang">
      <div class="nav-bottom-left">
        <p class="user-img"></p>
        <p class="user-name">{{ username }}</p>
        <p class="app-name" @click="handelSelectApp">{{ selectAppInfo.name }}
          <i class="el-icon-sort" style="transform: rotate(90deg);"></i>
        </p>
      </div>
      <p class="logout" @click="logout">{{ $t('logout') }}</p>
    </div>
    <div class="stage">
      <!-- Detaching an iframe destroys its browsing context, even under keep-alive. -->
      <EmbedFrame v-if="frameMounted" v-show="!!$route.meta.frame" class="stage-view" />
      <router-view
        class="stage-view"
        v-if="isRouterAlive && !$route.meta.frame"
        :rabitMsg="mapMsg"
        :MQState="MQState"
        :MQCount="MQCount"
      />
    </div>
    <EditorPreviewFloat
      v-if="editorPreview && editorPreview.layout"
      :page="editorPreview.page"
      :layout="editorPreview.layout"
      :theme="editorPreview.theme"
      :label="editorPreview.label"
      :MQState="MQState"
      :MQCount="MQCount"
      @close="closeEditorPreview"
    />
    <!-- 退出登录：确认类弹窗 -->
    <el-dialog :visible.sync="logoutVisible" :show-close="false" :close-on-click-modal="false" :center="true"
      :close-on-press-escape="false" width="420PX" custom-class="overlay-dialog" @close="closeDialog">
      <div class="dialog-body">
        <h2>{{ $t("logoutTitle") }}</h2>
        <p class="message">{{ $t("logoutConfirm") }}</p>
      </div>
      <div slot="footer">
        <div class="dialog-footer">
          <el-button class="cancel" @click="closeDialog">{{ $t("cancel") }}</el-button>
          <el-button class="confirm" @click="confirm">{{ $t("confirm") }}</el-button>
        </div>
      </div>
    </el-dialog>
    <!-- 选择 App：表单走右侧抽屉 -->
    <el-drawer :visible.sync="selectAppVisible" :show-close="false" :wrapper-closable="false"
      direction="rtl" size="420PX" custom-class="overlay-drawer" @close="closeDialog">
      <div slot="title" class="drawer-title">选择 App</div>
      <div class="drawer-stack">
        <el-form class="drawer-form" label-position="top" :hide-required-asterisk="true" :model="selectAppInfo">
          <el-form-item label="请选择 App">
            <el-select v-model="selectAppInfo.id" style="width: 100%;" placeholder="请选择 App" clearable>
              <el-option v-for="item in selectAppList" :key="item.id" :label="item.name" :value="item.id">
              </el-option>
            </el-select>
          </el-form-item>
        </el-form>
        <div class="drawer-foot">
          <div class="drawer-foot__actions">
            <el-button class="cancel" @click="closeDialog">取 消</el-button>
            <el-button class="confirm" @click="selsctAppConfirm">确 认</el-button>
          </div>
        </div>
      </div>
    </el-drawer>
    <PdaMessageDrawer ref="pda_message_drawer" :isMobile="isMobile" :messageInfo.sync="messageInfo"
      :totalMessages="totalMessages" :unreadCount="unreadMessagesCount" @changeMessageReminder="changeMessageReminder"
      @loadMore="handleLoadMore" @tabChange="handleTabChange" @resetPage="resetMessagePage"></PdaMessageDrawer>
  </div>
</template>

<script>
import { mapMutations } from "vuex";
import PdaMessageDrawer from "./components/PdaMessageDrawer";
import EditorPreviewFloat from "./views/other/EditorPreviewFloat.vue";
import { getBuildVersion } from "./buildVersion";
import { isOptionalMenu, readCreateMenus } from "./util/createMenus";
import { productTitle } from "./util/pageTitle";
import { shellEmbedNavItems } from "./util/shellEmbeds";
import { pluginHref, pluginOriginOf } from "./util/frameSrc";
import { readKanbanAuth, clearKanbanAuth } from "./util/autoLogin";
import { createKanbanRealtime } from "./util/kanbanRealtime";
import { registerWidget } from "./util/host";
import { rememberLocale, syncSessionLocale } from "./util/locale";
import { setPageId, appPath } from "./util/pageSession";

// 壳层在宿主里的监听者 id（消息中心订阅 notice）
const SHELL_LISTENER_ID = "shell";

export default {
  provide() {
    return {
      reload: this.reload,
      applyCreateMenus: this.applyCreateMenus,
      applyShellEmbeds: this.loadShellEmbeds,
      shellMenus: this.shellMenus,
    };
  },
  components: {
    EmbedFrame: () => import("./views/frame/EmbedFrame.vue"),
    PdaMessageDrawer, // 消息弹框
    EditorPreviewFloat,
  },
  data() {
    return {
      frameMounted: false,
      shellMenus: { items: [], ready: false, request: 0 },
      mapMsg: {},
      MQState: false,
      MQCount: 0,
      timeOut: null,

      name: "",
      username: "",
      version: null,
      current: null,
      timing: null,
      options: [
        {
          // appLis
          icon: "iconfont icon-zhuye",
          path: "/apps",
          name: "apps",
          authority: "Flex_AppList",
          isShow: false,
        },
        {
          icon: "iconfont icon-shezhi",
          path: "/settings",
          name: "settings",
          authority: "Flex_AppList",
          isShow: false,
        },
      ],

      // MQ地址选择控制变量
      MQIndex: 0,
      rabitMsg: {}, //mq拿到的消息
      // mq连接失败次数

      themeList: [],//主题数据
      backgroundImg: {},//主题背景图片

      isRouterAlive: false,
      isMobile: !!(typeof window !== "undefined" && window._config && window._config.PDAAPPInfo),
      title: "",

      logoutVisible: false,//退出登录

      /* PDA选择App弹框 开始*/
      selectAppVisible: false, //选择App弹框
      selectAppList: [], //选择App列表
      selectAppInfo: {
        name: '',
        id: null,
      }, //选择App列表
      /* PDA选择App弹框 结束*/
      /* PDA消息弹框 开始*/
      messageReminder: true,
      messageInfo: [],
      messagePage: 0, // 消息分页页码（新增）
      messagePageSize: 10, // 每页数量（新增）
      totalMessages: 0, // 总消息数（新增）
      unreadMessagesCount: 0, // 未读消息
      currentTab: 'all', // 新增当前标签状态
      baseUrl: (window._config?.baseUrlMessage || "").trim().replace(/\/+$/, ""), //vue文件可能会用到的baseUrl
      menuLogoPath: window._config.menuLogoPath, // 新增一个状态来判断是否允许手动登录
      /* PDA消息弹框 结束*/
      mqConfig: {},
      creatorBase: "",
      creatorOrigin: "",
      managerBase: "",
      managerOrigin: "",
      navPackedCount: -1,
      navHang: false,
      hangReserveW: 0,
      editorPreview: null,
      canvasNavOpen: false,
      canvasNavTimer: null,
    };
  },

  computed: {
    lanMark() {
      return this.$i18n.locale === "zh" ? "EN" : "中";
    },
    shownNavItems() {
      return this.options.filter(function (item) {
        return item.isShow;
      });
    },
    visibleNavItems() {
      if (this.navPackedCount < 0) return this.shownNavItems;
      return this.shownNavItems.slice(0, this.navPackedCount);
    },
    overflowNavItems() {
      if (this.navPackedCount < 0) return [];
      return this.shownNavItems.slice(this.navPackedCount);
    },
    overflowNavActive() {
      var current = this.current;
      return this.overflowNavItems.some(function (item) {
        return item.name === current;
      });
    },
    canvasNavCollapsed() {
      if (this.isMobile) return false;
      const path = this.$route && this.$route.path ? this.$route.path : "";
      if (path !== "/app" && path.indexOf("/app/") !== 0) return false;
      let showHeader = true;
      try {
        const stored = JSON.parse(localStorage.getItem("selectAppInfo") || "{}");
        if (stored && stored.showHeader === false) showHeader = false;
      } catch (e) { /* ignore */ }
      return showHeader === false;
    },
  },
  watch: {
    mapMsg(newVal, oldVal) {
      if (newVal == "reload") {
        this.isReload();
      }
    },
    $route: {
      immediate: true,
      handler(to) {
        if (!to) return;
        if (to.meta && to.meta.frame) this.frameMounted = true;
        if (to.meta && to.meta.frame === "embed") {
          this.loadShellEmbeds();
          this.current = "embed:" + to.params.id;
          sessionStorage.setItem("nav", this.current);
        } else if (to.meta && to.meta.frame) {
          this.current = to.name;
          sessionStorage.setItem("nav", to.name);
        } else if (to.path === "/apps" || to.path === "/settings") {
          this.current = to.name;
        }
        if (!(to.path === "/app" || (to.path && to.path.indexOf("/app/") === 0))) {
          this.canvasNavOpen = false;
        }
      },
    },
  },
  methods: {
    ...mapMutations(["SET_THEME_LIST", "SET_VIRTUALROUTER_LIST", "SET_PAGE_DATAPROPERTIES", "SET_PAGE_DATAAll"]),
    /* PDA消息弹框 开始*/
    // 获取未读信息的数量
    getMessageCount() {
      if (!this.baseUrl) return;
      this.$widget
        .service({
          url: `${this.baseUrl}/api/message/unread/count`,
          method: "get",
        }).then(res => {
          if (res.code == 0) {
            this.messageReminder = res.result > 0 ? false : true; // 根据数量更新角标
            this.unreadMessagesCount = res.result; // 更新未读消息数量
          }
        }).catch(function () {
          // 本机没有 message-api 时保持角标隐藏
        });
    },
    // 点击消息按钮
    showMessageInfo() {
      this.messagePage = 0; // 重置页码
      this.currentTab = 'all'; // 重置默认标签
      this.getMessageInfoList(); // 加载消息数据
    },
    // 获取消息信息
    getMessageInfoList() {
      if (!this.baseUrl) return;
      this.$refs.pda_message_drawer.initLoading = true;
      this.$widget
        .service({
          url: `${this.baseUrl}/api/message/list`,
          method: "get",
          params: {
            pageNum: this.messagePage,
            pageSize: this.messagePageSize,
            type: 0, // 假设需要用户ID参数
            isRead: this.currentTab === 'unread' ? false : null // 未读标签时添加查询条件
          }
        })
        .then(
          (res) => {
            const { code, message, result } = res;
            if (code === 0) {
              // 合并分页数据（如果是分页加载）
              this.messageInfo = this.messagePage === 0 ? result : [...this.messageInfo, ...result];
              this.totalMessages = res.count;
              // 检查是否有未读消息
              // const hasUnread = this.messageInfo.some(msg => !msg.read);
              // this.messageReminder = !hasUnread; // 有未读时显示角标
            }
            this.$refs.pda_message_drawer.initLoading = false;
            this.$refs.pda_message_drawer.visible = true; // 显示消息弹框;
            this.$refs.pda_message_drawer.isLoading = false;
          },
          (err) => {
            this.$message.error('获取消息失败');
            this.$refs.pda_message_drawer.initLoading = false;
          }
        );
    },
    // 处理子组件标签切换
    handleTabChange(tabName) {
      this.currentTab = tabName;
    },
    // 处理子组件重置分页
    resetMessagePage() {
      this.messagePage = -1;
    },
    // 修改消息角标
    changeMessageReminder() {
      this.getMessageCount(); // 重新获取未读消息数量
      // const hasUnread = this.messageInfo.some(msg => !msg.read);
      // this.messageReminder = !hasUnread;
    },
    // 处理加载更多（修改）
    handleLoadMore(activeTab) {
      this.messagePage += 1;
      this.currentTab = activeTab; // 同步当前标签状态
      this.getMessageInfoList();
    },
    /* PDA消息弹框 结束*/
    handelRefresh() {
      this.messagePage = 0; // 重置页码
      location.reload(true);
    },
    // 获取App数据
    handelSelectApp() {
      this.$api
        .getAppList({
          page: 0,
          size: 10000,
          isRelease: true,
          type: 1,
        })
        .then(
          (res) => {
            const { code, message, result, count } = res;
            if (code == 0) {
              if (result && Array.isArray(result) && result.length > 0) {
                this.selectAppList = result;
                // 在数组前加上一个空数据
                this.selectAppVisible = true;
              } else {
                this.selectAppList = [];
              }
            }
          },
          (err) => {
            this.selectAppList = [];
          }
        );
    },
    selsctAppConfirm() {
      console.log("this.selectAppInfo.id", this.selectAppInfo);
      const appInfo = this.selectAppList.filter(item => item.id == this.selectAppInfo.id);
      if (appInfo.length > 0) {
        const selectAppInfo = Object.assign({ id: appInfo[0].id, name: appInfo[0].name }, appInfo[0].stats);
        this.selectAppInfo = Object.assign({}, selectAppInfo)
        localStorage.setItem("selectAppInfo", JSON.stringify(selectAppInfo));
        setPageId(appInfo[0].homeUrl);
        this.SET_VIRTUALROUTER_LIST([]);
        this.SET_PAGE_DATAPROPERTIES({});
        this.SET_PAGE_DATAAll({});
        const path = appInfo[0].homeUrl ? appPath(appInfo[0].homeUrl) : "/app";
        if (this.$route.path === path) this.reload();
        else this.$router.push({ path: path });
        this.closeDialog();
      }
    },
    // 控制页面刷新的方法
    reload() {
      this.isRouterAlive = false;
      this.$nextTick(function () {
        this.isRouterAlive = true;
      });
    },
    goHome() {
      this.current = "apps";
      this.canvasNavOpen = false;
      sessionStorage.setItem("nav", "apps");
      if (this.$route.path !== "/apps") this.$router.push({ path: "/apps" });
    },
    openCanvasNav() {
      if (this.canvasNavTimer) {
        clearTimeout(this.canvasNavTimer);
        this.canvasNavTimer = null;
      }
      this.canvasNavOpen = true;
      this.packNav();
    },
    keepCanvasNav() {
      if (!this.canvasNavCollapsed) return;
      this.openCanvasNav();
    },
    scheduleCloseCanvasNav() {
      if (!this.canvasNavCollapsed) return;
      if (this.canvasNavTimer) clearTimeout(this.canvasNavTimer);
      this.canvasNavTimer = setTimeout(() => {
        this.canvasNavOpen = false;
        this.canvasNavTimer = null;
      }, 280);
    },
    changeLan() {
      var lang = this.$i18n.locale === "zh" ? "en" : "zh";
      rememberLocale(lang);
      syncSessionLocale(lang);
      this.$i18n.locale = lang;
      this.refreshPluginHrefs();
      this.$EventBus.$emit("kanban:locale", lang);
      this.packNav();
    },
    refreshPluginHrefs() {
      this.options = this.options.map((item) => this.withPluginHref(item));
    },
    withPluginHref(item) {
      const base = item.host === "manager" ? this.managerBase : this.creatorBase;
      if (!item.hash || !base) return item;
      return Object.assign({}, item, { href: pluginHref(base, item.hash, sessionStorage.getItem("language") || this.$i18n.locale || "zh") });
    },
    closeEditorPreview() {
      this.editorPreview = null;
      this.$EventBus.$emit("kanban:preview-closed");
    },
    onFrameMessage(event) {
      if (event.origin !== window.location.origin) return;
      const data = event && event.data;
      if (!data || data.type !== "kanban:preview") return;
      if (data.action === "close") {
        this.editorPreview = null;
        return;
      }
      this.editorPreview = {
        page: data.page || {},
        layout: data.layout || {},
        theme: data.theme || {},
        label: data.label || "",
      };
    },
    viewerPluginPath(hash, host) {
      if (host === "manager") return "/manage";
      if (hash === "/apps") return "/editor";
      return hash;
    },
    pluginNavItem(item, base, host) {
      return {
        icon: item.icon,
        name: item.name,
        authority: item.authority,
        hash: item.hash,
        host: item.host || host,
        path: item.path || this.viewerPluginPath(item.hash, host),
        href: pluginHref(base, item.hash, sessionStorage.getItem("language") || this.$i18n.locale || "zh"),
        isShow: false,
      };
    },
    fallbackPluginNav(host) {
      if (host === "creator") {
        return [
          { name: "appEditor", hash: "/apps", authority: "Flex_AppManage", icon: "iconfont icon-app" },
          { name: "theme", hash: "/themes", authority: "Flex_AppManage", icon: "iconfont icon-page" },
        ];
      }
      if (host === "manager") {
        return [
          { name: "manage", hash: "/widgets", authority: "FlexKanban_widget", icon: "iconfont icon-liebiao" },
        ];
      }
      return [];
    },
    async fetchPluginNav(base, host) {
      try {
        const navRes = await fetch(base + "nav.json", { cache: "no-store" });
        if (navRes.ok) {
          const items = await navRes.json();
          if (Array.isArray(items) && items.length) {
            return items.map((item) => this.pluginNavItem(item, base, host));
          }
        }
      } catch (e) {
        // nav.json 没有时用内置项，菜单不能因此消失
      }
      return this.fallbackPluginNav(host).map((item) => this.pluginNavItem(item, base, host));
    },
    async loadCompanionNav() {
      try {
        const res = await this.$api.getNav();
        const body = res && res.result;
        if (!body) return;
        const extras = [];
        const creator = body.creator;
        if (creator && creator.enabled && creator.base) {
          this.creatorBase = creator.base;
          this.creatorOrigin = pluginOriginOf(creator.base);
          try {
            extras.push.apply(extras, await this.fetchPluginNav(creator.base, "creator"));
          } catch (e) {
            // Creator 菜单拉失败时其余菜单仍可用
          }
        }
        const manager = body.manager;
        if (manager && manager.enabled && manager.base) {
          this.managerBase = manager.base;
          this.managerOrigin = pluginOriginOf(manager.base);
          try {
            extras.push.apply(extras, await this.fetchPluginNav(manager.base, "manager"));
          } catch (e) {
            // Manager 菜单拉失败时其余菜单仍可用
          }
        }
        if (!extras.length) return;
        const settings = this.options.find((item) => item.name === "settings");
        const base = this.options.filter((item) => item.name !== "settings" && !item.hash);
        this.options = base.concat(extras).concat(settings ? [settings] : []);
        this.applyShellEmbeds();
      } catch (e) {
        // 插件未开或 nav 失败时只保留 Viewer 菜单
      }
    },
    // 获取主题列表
    getThemeList() {
      this.isRouterAlive = false;
      this.$api
        .getThemeList()
        .then((res) => {
          const { code, result } = res;
          if (code == 0) {
            if (result && Array.isArray(result) && result.length > 0) {
              this.themeList = result;
              this.SET_THEME_LIST(this.themeList);
            } else {
              this.themeList = [];
            }
          }
          this.isRouterAlive = true;
        },
          (err) => {
            this.themeList = [];
            this.isRouterAlive = true;
          }
        );
    },
    // 刷新页面
    isReload() {
      window.location.reload();
    },
    // 判断是否有权限
    authority() {
      this.applyCreateMenus();
    },
    applyCreateMenus() {
      var raw = sessionStorage.getItem("authorities");
      var arr = {};
      try {
        arr = raw ? JSON.parse(raw) : {};
      } catch (e) {
        arr = {};
      }
      var flags = readCreateMenus();
      this.options = this.options.map((item) => {
        if (item.host === "embed") {
          item.isShow = item.visible !== false;
          return item;
        }
        var allowed = !raw || (arr[item.authority] && arr[item.authority].read == 1);
        if (isOptionalMenu(item.name)) allowed = allowed && flags[item.name];
        item.isShow = allowed;
        return item;
      });
      if (this.$route.meta && this.$route.meta.frame === "embed") {
        var embedId = this.$route.params && this.$route.params.id;
        var embedHit = this.options.filter(function (item) {
          return item.host === "embed" && item.embedId === embedId && item.isShow;
        })[0];
        if (this.shellMenus.ready && !embedHit) this.$router.push("/apps");
      } else if (isOptionalMenu(this.$route.name) && !flags[this.$route.name]) {
        this.$router.push("/apps");
      }
      this.packNav();
    },
    async loadShellEmbeds(resetId) {
      const menus = this.shellMenus;
      const request = ++menus.request;
      menus.ready = false;
      let items = [];
      try {
        const res = await this.$api.getShellEmbeds();
        if (res.code === 0 && Array.isArray(res.result)) items = res.result;
      } catch (e) {
        // Fail closed when the current permissions cannot be verified.
      }
      if (request !== menus.request) return;
      menus.items = items;
      menus.ready = true;
      this.applyShellEmbeds(resetId);
    },
    applyShellEmbeds(resetId) {
      var embeds = shellEmbedNavItems(this.shellMenus.items);
      var rest = this.options.filter(function (item) {
        return item.host !== "embed";
      });
      var settings = rest.filter(function (item) {
        return item.name === "settings";
      })[0];
      var base = rest.filter(function (item) {
        return item.name !== "settings";
      });
      this.options = base.concat(embeds).concat(settings ? [settings] : []);
      this.applyCreateMenus();
      this.$EventBus.$emit("kanban:shell-embeds", resetId);
    },
    navLabel(item) {
      if (item && item.host === "embed") return item.label || item.name;
      return this.$t(item.name);
    },
    click(item) {
      this.current = item.name;
      sessionStorage.setItem("nav", item.name);
      if (item.path === "/apps") this.canvasNavOpen = false;
      if (item.path) this.$router.push({ path: item.path });
    },
    onOverflowNav(name) {
      var item = this.shownNavItems.find(function (row) {
        return row.name === name;
      });
      if (item) this.click(item);
    },
    packNav() {
      var self = this;
      this.$nextTick(function () {
        self.measureNavPack();
        self.$nextTick(function () {
          self.measureNavPack();
        });
      });
    },
    countNavFit(boxes, n, avail) {
      var used = 0;
      var i;
      for (i = 0; i < n; i++) {
        var w = boxes[i].getBoundingClientRect().width;
        if (used + w > avail + 0.5) return i;
        used += w;
      }
      return n;
    },
    measureNavPack() {
      var center = this.$refs.navCenter;
      var measure = this.$refs.navMeasure;
      if (!center || !measure || this.isMobile) return;
      var boxes = measure.querySelectorAll(".item_box");
      var n = this.shownNavItems.length;
      if (!n) {
        this.navPackedCount = -1;
        this.navHang = false;
        return;
      }
      if (!this.navHang && this.$refs.userIsland) {
        var island = this.$refs.userIsland.getBoundingClientRect().width;
        var logoutBtn = this.$refs.topLogout;
        var logoutW = logoutBtn ? logoutBtn.getBoundingClientRect().width : 0;
        this.hangReserveW = island + logoutW + 8;
      }
      var avail = center.clientWidth;
      var withIsland = this.navHang ? avail - this.hangReserveW : avail;
      var count = this.countNavFit(boxes, n, withIsland);
      this.navHang = count < 1;
      this.navPackedCount = count >= n ? -1 : count;
    },

    init() {
      const fromRoute = this.$route && this.$route.name;
      this.current = fromRoute || sessionStorage.getItem("nav") || "apps";
    },

    // 退出登录
    logout() {
      // sessionStorage.removeItem("token");
      // this.$message({
      //   message: "已退出登录",
      //   type: "warning",
      // });
      // this.$router.push({ path: "/" });
      this.logoutVisible = true;
    },
    // 退出系统弹框点击取消
    closeDialog() {
      this.logoutVisible = false;
      this.selectAppVisible = false;
      this.selectAppList = [];
    },
    // 点击确认退出系统
    confirm() {
      const leave = () => {
        sessionStorage.removeItem("token");
        sessionStorage.removeItem("language");
        sessionStorage.removeItem("authorities");
        localStorage.removeItem("kanbanAuth");
        this.$router.push({ path: "/login", query: { signedOut: "1" } });
        this.logoutVisible = false;
      };
      const req = this.$api.logoutApi && this.$api.logoutApi();
      if (!req || !req.then) {
        leave();
        return;
      }
      req.then(leave, leave);
    },
    handleFlowMessage(data) {
      if (this.mqConfig.responseNotification == false) {
        return;
      }
      this.unreadMessagesCount = data.count;
      this.messageReminder = data.count > 0 ? false : true;
      if (data.message && data.message.messageType == 0) {
        this.getMessageCount();
      }
      this.$widget.showMessageHandler(data);
    },
    // MQ
    // 请求拿信息
    startRealtime() {
      const self = this;
      if (this.realtime) {
        this.realtime.disconnect();
      }
      this.realtime = createKanbanRealtime({
        onAuthFailure: function (status, token) {
          if (status === 403) {
            if (self.$Message) self.$Message.error("当前账号无权订阅实时消息");
            return;
          }
          const saved = readKanbanAuth();
          if (saved && saved.token === token) clearKanbanAuth();
          if (sessionStorage.getItem("token") === token) sessionStorage.removeItem("token");
          self.$router.replace({ path: "/login", query: { redirect: self.$route.fullPath } });
        },
        onOpen: function () {
          self.MQState = true;
          self.MQCount++;
        },
        onClose: function () {
          self.MQState = false;
        },
        onEvent: function (data) {
          self.dispatchRealtime(data);
        },
      });
      this.realtime.connect();
    },
    isCurrentApp(appId) {
      const shown = window.__kanbanAppId;
      if (shown) return String(shown) === String(appId);
      try {
        const stored = JSON.parse(localStorage.getItem("selectAppInfo") || "{}");
        if (!stored || !stored.id) return true;
        return String(stored.id) === String(appId);
      } catch (e) {
        return true;
      }
    },
    dispatchRealtime(data) {
      try {
        if (!data) {
          return;
        }
        if (data.instanceId == sessionStorage.getItem("instanceId") || data.instanceId == '*') {
          if (data.appId && !this.isCurrentApp(data.appId)) {
            return;
          }
          this.mapMsg = data;
          if (data.eventName && data.handler !== "navigate") {
            const host = window.widgetHost;
            const ids = host && host.listeners ? host.listeners(data.eventName) : [];
            ids.forEach((id) => {
              const port = host.listenPort ? host.listenPort(id) : data.eventName;
              this.$EventBus.$emit(id + "_" + port, data.data);
              if (port !== data.eventName) {
                this.$EventBus.$emit(id + "_" + data.eventName, data.data);
              }
            });
          }
        } else {
          this.mapMsg = data;
        }
      } catch (e) {
        console.log("realtime 消息错误", e);
      }
    },
    checkIsMobile() {
      this.isMobile = !!(window._config && window._config.PDAAPPInfo);
    },
    onShellResize() {
      this.checkIsMobile();
      this.packNav();
    },
    PdaVoicePlay(data) {
      // 获取当前时间 格式类似于 2024-4-15 12:00:00
      // console.log("执行PDA的消息的时间", this.$util.formatDate(new Date()));
      // console.log("执行PDA的消息", data);
      let messageInfo = data;
      if (typeof data === "string") {
        try {
          messageInfo = JSON.parse(data);
        } catch (err) {
          this.$message.warning("PDA消息数据格式错误");
          return;
        }
      }
      this.$widget.showMessageHandler(messageInfo);
    },
    notifyConfig(data) {
      // 获取当前时间 格式类似于 2024-4-15 12:00:00
      // console.log("收到app禁止mq消息通知", this.$util.formatDate(new Date()), data);
      if (data) {
        Android.onPdaConfigResult(JSON.stringify({
          audioConfig: window._config.audioConfig, // 语音配置信息
          audioInfo: window._config.audioInfo, // 语音配置信息
          broadcastConfig: window._config.broadcastConfig, // 语音配置信息
          mqConfig: window._config.mqConfig, // 语音配置信息
        }));
        const mqConfig = JSON.parse(data);
        this.mqConfig = Object.assign(this.mqConfig, mqConfig);
      }
    }
  },

  created() {
    this.version = getBuildVersion();
    this.mqConfig = window._config.mqConfig;
    syncSessionLocale(this.$i18n.locale);
    this.init();
    if (!this.shellMenus.request) this.loadShellEmbeds();
    this.loadCompanionNav();
    // 壳层自己也是一个监听者：消息中心订阅 eventName=notice（Service 入口把 message-api 的 type:notice 统一成事件信封）
    if (window.widgetHost && window.widgetHost.listen) {
      registerWidget(SHELL_LISTENER_ID, { emits: [], listens: [{ name: "notice" }] });
      window.widgetHost.listen(SHELL_LISTENER_ID, ["notice"]);
      this.$EventBus.$on(SHELL_LISTENER_ID + "_notice", this.handleFlowMessage);
    }
    this.startRealtime();
    this.getThemeList(); // 获取主题数据
    this.$widget.reload = this.reload.bind(this);
    this.title = productTitle();
    this.checkIsMobile();
    window.addEventListener("resize", this.onShellResize);
    if (!localStorage.getItem("selectAppInfo") && this.isMobile) {
      this.handelSelectApp();
    }
    if (localStorage.getItem("selectAppInfo") && this.isMobile) {
      this.selectAppInfo = Object.assign({}, JSON.parse(localStorage.getItem("selectAppInfo")));
    }
    this.username = sessionStorage.getItem("username") ? sessionStorage.getItem("username") : "";
    this.name = this.username ? String(this.username).charAt(0).toUpperCase() : "";
    this.getMessageCount(); // 初始化获取消息
  },
  mounted() {
    // 客户端事件订阅（前后端通信）：
    // 宿主壳子调用 window.notify(data) / window.notifyConfig(data) 时，
    // 由 clientSync 的转发器统一 emit 到事件总线，再 fan-out 到这里的 handler。
    this.$onClient('notify', this.PdaVoicePlay);
    this.$onClient('notifyConfig', this.notifyConfig);
    this.packNav();
    window.addEventListener("message", this.onFrameMessage);
  },
  beforeDestroy() {
    this.shellMenus.request++;
    if (this.canvasNavTimer) {
      clearTimeout(this.canvasNavTimer);
      this.canvasNavTimer = null;
    }
    if (this.realtime) {
      this.realtime.disconnect();
    }
    if (window.widgetHost && window.widgetHost.unlisten) {
      window.widgetHost.unlisten(SHELL_LISTENER_ID);
      this.$EventBus.$off(SHELL_LISTENER_ID + "_notice", this.handleFlowMessage);
    }
    window.removeEventListener("message", this.onFrameMessage);
    window.removeEventListener("resize", this.onShellResize);
    if (this.timeOut) {
      clearInterval(this.timeOut);
    }
    if (this.timing) {
      clearInterval(this.timing);
    }
  },
};
</script>

<style lang="scss" scoped>
.index {
  height: 100%;
  min-width: 320PX;
  display: flex;
  flex-direction: column;
  font-family: "PingFang SC", "Microsoft YaHei", "Noto Sans SC", sans-serif;
  font-weight: 400;
  -webkit-font-smoothing: auto;
  position: relative;
}

.index.is-app-canvas .nav {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  z-index: 50;
  transform: translateY(-100%);
  pointer-events: none;
  box-shadow: none;
}

.index.is-app-canvas .nav.is-open {
  transform: translateY(0);
  pointer-events: auto;
  box-shadow: 0 2px 8px rgb(158, 157, 157);
}

.nav-hotzone {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 52PX;
  z-index: 40;
  pointer-events: none;
}

.nav-hotzone .nav-orb {
  pointer-events: auto;
}

.nav-orb {
  position: absolute;
  top: 12PX;
  right: 16PX;
  z-index: 41;
  min-width: 56PX;
  height: 32PX;
  padding: 0 12PX;
  border: 0;
  border-radius: 16PX;
  background: #183560;
  color: #fff;
  font-size: 13px;
  line-height: 32PX;
  cursor: pointer;
  opacity: 0.28;
  box-shadow: none;
  transition: opacity 0.16s ease, background 0.16s ease, box-shadow 0.16s ease;
}

.nav-orb:hover,
.nav-orb:focus {
  opacity: 1;
  background: #21467a;
  box-shadow: 0 2PX 8PX rgba(8, 29, 59, 0.35);
}

.stage {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;
  position: relative;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  background: #dce1e9;
}

.stage-view {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;
  height: 100%;
  overflow: hidden;
}

.nav {
  flex: 0 0 auto;
  width: 100%;
  height: 64PX;
  background: #183560;
  display: flex;
  box-shadow: 0 2px 8px rgb(158, 157, 157);

  .left {
    flex: 0 1 auto;
    min-width: 64PX;
    max-width: 260PX;
    height: 100%;
    display: flex;
    align-items: center;
    color: #fff;
    cursor: pointer;

    .logo {
      flex: 0 0 auto;
      margin: 0 12PX;
      width: 40PX;
      height: 40PX;
      display: flex;
      align-items: center;

      img {
        width: 40PX;
        height: 40PX;
        object-fit: contain;
      }

      .virtual-logo {
        width: 40px;
        height: 40px;
        background: #fff;
        border-radius: 50%;
      }
    }

    .box {
      min-width: 0;
      overflow: hidden;
      padding-right: 12PX;

      .name {
        display: grid;
        justify-items: start;
        min-width: 0;
        width: max-content;
        max-width: 100%;
        letter-spacing: 0;
        font-size: 16px;
        font-weight: 600;
        line-height: 22PX;
        text-align: left;
      }

      .name-live {
        grid-area: 1 / 1;
        white-space: nowrap;
      }

      .name-live {
        overflow: hidden;
        text-overflow: ellipsis;
        max-width: 100%;
      }

      .version {
        margin-top: 6PX;
        color: #95aac9;
        font-size: 12px;
        line-height: 16PX;
        text-align: left;
      }
    }
  }

  .center {
    position: relative;
    flex: 1 1 auto;
    min-width: 0;
    height: 64PX;
    display: flex;
    align-items: stretch;
    overflow: hidden;

    .center-measure {
      position: absolute;
      left: 0;
      top: 0;
      visibility: hidden;
      display: flex;
      height: 64PX;
      pointer-events: none;
    }

    .item_box {
      position: relative;
      flex: 0 0 76PX;
      width: 76PX;
      height: 100%;

      .item {
        position: relative;
        box-sizing: border-box;
        height: 100%;
        width: 100%;
        min-width: 0;
        padding: 0 4PX;
        cursor: pointer;
        color: #c0c4cc;
        transition: color 0.2s, background-color 0.2s;

        .navicon {
          display: flex;
          flex-direction: column;
          justify-content: center;
          align-items: center;
          height: 100%;

          i {
            margin-top: 0;
            font-size: 18px;
          }

          .text {
            display: block;
            margin-top: 4PX;
            width: 100%;
            font-size: 13px;
            line-height: 18PX;
            white-space: nowrap;
            text-align: center;
            overflow: hidden;
            text-overflow: ellipsis;
          }
        }

        span {
          position: absolute;
          bottom: 0;
          left: 0;
          background-color: #fff;
          width: 100%;
          height: 2px;
          opacity: 0;
        }
      }

      .item:hover,
      .item_hover {
        color: #fff;
        background-color: #081d3b;
      }

      .item:hover span,
      .item_hover span {
        opacity: 1;
      }
    }
  }

  .right {
    flex: 0 0 auto;
    height: 64PX;
    position: relative;
    background-color: transparent;
    display: flex;
    align-items: center;
    padding: 0 10PX;

    .nav-tools {
      flex: 0 0 auto;
      display: flex;
      align-items: center;
      margin-right: 8PX;

      .top-refresh {
        cursor: pointer;
        width: 28PX;
        height: 28PX;
        padding: 0;
        border: 0;
        background-color: #395580;
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: 16px;
        color: #7793BB;
        border-radius: 3px;
      }

      .nav-more-btn {
        display: flex;
        align-items: center;
        justify-content: center;
        box-sizing: border-box;
        width: 64PX;
        height: 28PX;
        padding: 0 8PX;
        border: 0;
        border-radius: 3PX;
        background-color: #395580;
        color: #d5deea;
        font-size: 13px;
        line-height: 28PX;
        white-space: nowrap;
        cursor: pointer;
      }

      .nav-more-btn i {
        margin-right: 6PX;
        font-size: 14px;
      }

      .nav-more-btn.is-active {
        color: #fff;
        background-color: #081d3b;
      }

      .nav-more-tool + .top-refresh,
      .top-refresh + .message-dot,
      .message-dot + .top-logout,
      .top-refresh + .top-logout {
        margin-left: 8PX;
      }

      .lan-mark {
        font-size: 12px;
        font-weight: 600;
        line-height: 1;
      }

      .message-dot {
        flex: 0 0 28PX;
        width: 28PX;
        height: 28PX;
        display: flex;
        align-items: center;
        justify-content: center;
        line-height: 1;
        overflow: visible;
      }

      .message-dot ::v-deep .el-badge {
        width: 28PX;
        height: 28PX;
        line-height: 28PX;
        vertical-align: top;
      }

      .top-logout {
        box-sizing: border-box;
        height: 28PX;
        min-width: 0;
        padding: 0 8PX;
        border: 0;
        border-radius: 3PX;
        background-color: #395580;
        color: #d5deea;
        font-size: 13px;
        line-height: 28PX;
        white-space: nowrap;
        cursor: pointer;
      }

      ::v-deep .el-badge__content.is-dot {
        width: 7px;
        height: 7px;
      }

      ::v-deep .el-badge__content {
        border: 0px;
        background-color: #FF6064;
      }
    }
  }

  .user-island {
    flex: 0 0 auto;
    height: 64PX;
    display: flex;
    align-items: center;
    padding-right: 10PX;
  }

  .user {
    box-sizing: border-box;
    width: auto;
    min-width: 0;
    max-width: 72PX;
    overflow: visible;
    display: flex;
    flex-direction: row;
    justify-content: flex-start;
    align-items: center;
    margin-right: 8PX;

    .p1 {
      box-sizing: border-box;
      width: 100%;
      letter-spacing: 0;
      color: #fff;
      font-size: 13px;
      line-height: 18PX;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
  }

  .avater {
    flex: 0 0 auto;
    user-select: none;
    display: flex;
    align-items: center;

    p {
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 16px;
      color: #183560;
      border-radius: 50%;
      width: 36PX;
      height: 36PX;
      background-color: #dce1e9;
    }
  }
}

.index ::v-deep .overlay-dialog {
  width: 420PX;
}

.drawer-title {
  font-size: 22px;
  font-weight: 700;
  color: #183560;
  line-height: 1.2;
}

.dialog-body {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 8PX 0 4PX;

  h2 {
    margin: 0;
    text-align: center;
    font-size: 20px;
    font-weight: 700;
    color: #183560;
    line-height: 28PX;
  }

  .message {
    margin: 16PX 0 0;
    font-size: 16px;
    color: #081D3B;
    line-height: 24PX;
  }
}

.dialog-footer,
.foot-button {
  display: flex;
  justify-content: center;
  gap: 12PX;
}

.dialog-footer ::v-deep .el-button,
.foot-button ::v-deep .el-button {
  width: 160PX;
  height: 50PX;
  border-radius: 0;
  font-size: 16px;
}

.dialog-footer ::v-deep .cancel,
.foot-button ::v-deep .cancel {
  background: #dce1e9;
  border-color: #dce1e9;
  color: #183560;
}

.dialog-footer ::v-deep .confirm,
.foot-button ::v-deep .confirm {
  background: #183560;
  border-color: #183560;
  color: #fff;
}

.layout_coment {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  height: 100%;
}

.drawerfoot {
  margin: 20PX 0;
}

.dialog-right-form {
  width: 100%;

  ::v-deep .el-form-item__label {
    font-size: 16px;
    color: #364A68;
    line-height: 24PX;
  }

  ::v-deep .el-input__inner {
    height: 40PX;
    font-size: 16px;
    border-radius: 0;
  }
}

.nav-compact {
  width: 100%;
  height: 71PX;
  display: flex;
  align-items: center;
  box-sizing: border-box;
  overflow: visible;

  .top {
    height: 43PX;
    width: 100%;
    min-width: 0;
    box-sizing: border-box;
    display: flex;
    align-items: center;
    justify-content: space-between;
    color: #fff;
    padding: 0 15PX;

    .top-left {
      display: flex;
      min-width: 0;
      flex: 1;
      cursor: pointer;
    }

    .top-right {
      display: flex;
      flex-shrink: 0;
      align-items: center;

      .nav-more-mobile + .top-refresh,
      .top-refresh + .message-dot,
      .message-dot + .refresh-icon {
        margin-left: 8PX;
      }

      .nav-more-btn {
        display: flex;
        align-items: center;
        height: 34PX;
        padding: 0 10PX;
        border: 0;
        border-radius: 3PX;
        background-color: #395580;
        color: #d5deea;
        font-size: 13px;
        line-height: 34PX;
        cursor: pointer;
      }

      .nav-more-btn i {
        margin-right: 6PX;
        font-size: 16px;
      }

      .lan-mark {
        font-size: 12PX;
        font-weight: 600;
        line-height: 1;
      }

      .message-dot {
        ::v-deep .el-badge__content.is-dot {
          line-height: 7PX !important;
          width: 7PX !important;
          height: 7PX !important;
        }

        ::v-deep .el-badge__content {
          line-height: 10PX !important;
          border: 0px !important;
          background-color: #FF6064;
        }
      }
    }

    .logo {
      width: 43PX;
      height: 43PX;
      line-height: 43PX;

      img {
        width: 43PX;
        height: 43PX;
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
        margin-top: 4PX;
        font-size: 12PX;
        line-height: 16PX;
        color: #95AAC9;
      }
    }

    .top-refresh {
      cursor: pointer;
      width: 34PX;
      height: 34PX;
      background-color: #395580;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 20PX;
      color: #7793BB;
      border-radius: 3PX;
    }

    .refresh-icon {
      margin-left: 13PX;
    }
  }
}

.nav-bottom {
  padding: 0px 15PX;
  height: 38PX;
  width: 100%;
  background-color: #fff;
  display: flex;
  align-items: center;
  justify-content: space-between;

  .nav-bottom-left {
    display: flex;
    align-items: center;

    .user-img {
      width: 27PX;
      height: 27PX;
      border-radius: 50%;
      background-color: #dce1e9;
      margin-right: 15PX;
    }

    .user-name {
      font-size: 14PX;
    }

    .app-name {
      min-width: 84PX;
      padding: 0PX 10PX;
      height: 27PX;
      background-color: #589CFF;
      color: #fff;
      font-size: 14PX;
      border-radius: 14PX;
      line-height: 27PX;
      margin-left: 10PX;
      cursor: pointer;
    }
  }

  .logout {
    font-size: 14px;
    line-height: 28PX;
    color: #081D3B;
    cursor: pointer;
  }
}

@media (max-width: 768px) {
  .index ::v-deep .overlay-dialog {
    width: 90vw;
  }

  .dialog-footer ::v-deep .el-button,
  .foot-button ::v-deep .el-button {
    width: 40%;
  }
}
</style>

<style lang="scss">
.nav-more-popper.el-dropdown-menu {
  min-width: 200PX;
  padding: 8PX 0;
  margin-top: 8PX !important;
  border: 0;
  border-radius: 4PX;
  box-shadow: 0 8PX 24PX rgba(8, 29, 59, 0.18);
}

.nav-more-popper .el-dropdown-menu__item {
  display: flex;
  align-items: center;
  min-height: 48PX;
  line-height: 22PX;
  padding: 0 20PX;
  font-size: 15px;
  color: #183560;
}

.nav-more-popper .el-dropdown-menu__item i {
  margin-right: 10PX;
  font-size: 18px;
  color: #5b6b82;
}

.nav-more-popper .el-dropdown-menu__item span {
  font-size: 15px;
  line-height: 22PX;
}

.nav-more-popper .el-dropdown-menu__item:hover,
.nav-more-popper .el-dropdown-menu__item:focus {
  background: #f4f6f9;
  color: #183560;
}

.nav-more-popper .el-dropdown-menu__item:hover i,
.nav-more-popper .el-dropdown-menu__item:focus i {
  color: #183560;
}
</style>
