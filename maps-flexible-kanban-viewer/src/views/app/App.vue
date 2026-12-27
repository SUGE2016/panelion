<template>
  <div class="pagevue" id="appBody">
    <p v-if="pageUnavailable" role="alert">{{ $t("pageUnavailable") }}</p>
    <div class="pagecomment" :style="themeInfo && themeInfo.global ? themeInfo.global : ''"
      v-if="!pageUnavailable && !isFullscreen" v-loading="pageloading" id="pageContent" ref="pageContent">
      <template v-if="selectlayout.id">
      <div class="pagevuenav" :style="pagestylestr"
        v-if="showPageChrome">
        <div class="top_componet">
          <div v-for="navitem in pageheader" :key="navitem.widgetId + navitem.uniqueName"
            v-on:[navitem.eventType]="eventBus(navitem.widgetId, navitem.eventName)">
            <component
              v-if="pageDataControls[navitem.widgetId] ? pageDataControls[navitem.widgetId][navitem.uniqueName] : false"
              :is="navitem.element">{{ navitem.label }}</component>
          </div>
        </div>
        <div class="top_icon">
          <div class="top_fullscreen" v-if="selectpageObj && selectpageObj.options && selectpageObj.options.fullscreen" @click="fullScreen">
            <i class="el-icon-full-screen"></i>
          </div>
        </div>
      </div>
      <div class="pagevueconment " v-if="selectlayout.id"
        :style="{ height: showPageChrome ? '' : '100%', }">
        <Preview ref="preview" :treedata="selectlayout" :pagestyle="pagestyle" @init="widgetLoaded" :widgetstate="widgetstate" :MQState="MQState" :MQCount="MQCount"></Preview>
      </div>
      </template>
      <div v-else class="pagenocomment">{{ $t('appEmptyPage') }}</div>
    </div>
    <SelectCurrentpage :showselectpage="showselectpage" :selectpageObj="selectpageObj" :pageList="pageList"
      @hideselectpage="hideselectpage" @init="init"></SelectCurrentpage>
    <WidgetDialog></WidgetDialog>
    <WidgetDrawer></WidgetDrawer>
  </div>
</template>
<script>
import SelectCurrentpage from "./Modal/SelectCurrentpage.vue";
import WidgetDialog from "../other/WidgetDialog.vue";
import WidgetDrawer from "../other/WidgetDrawer.vue";
import { mapState, mapMutations } from "vuex";
import screenfull from "screenfull";
import { getPageId, setPageId, appPath } from "../../util/pageSession";
export default {
  name: "AppPage",
  data() {
    return {
      baseUrl: window._config ? window._config.baseUrl : "", //vue文件可能会用到的baseUrl
      authorities: {}, //权限数据
      pageUnavailable: false,
      pageloading: false, //页面的loading
      componentsdata: {},
      pageList: [], //页面list
      selectpageObj: {}, //当前选择的page
      currentpageid: null, //当前选择的page id

      showselectpage: false, //选择的page的右侧抽屉
      selectlayout: {}, //当前页面的槽位树
      pagestyle: {}, //选择page后查询到的page选的样式
      pagestylestr: "", //选择page后查询到的page选的样式
      isFullscreen: false,
      /* 动态组件 开始*/
      pageheader: [], //存储头部的功能组件
      widgeteventbus: {},
      widgetstate: false, //widget处于编辑状态下
      /* 动态组件 结束*/
      /* App 是否显示头部菜单 开始*/
      selectAppInfo: {},
      /* App 是否显示头部菜单 结束*/
      themeInfo: {
        global: {
          '--kanban--page--background': "#e4e7ed",
          '--kanban--panel--background': "#e4e7ed",
        }
      },//主题颜色（需要通过接口获取）
    };
  },
  components: {
    SelectCurrentpage,
    WidgetDialog,
    WidgetDrawer,
  },
  created() {
    this.$widget.fullScreen = this.fullScreen;
    this.$widget.exitScreen = this.exitScreen;
    document.addEventListener("fullscreenchange", this.handleFullscreenChange);
    document.addEventListener("webkitfullscreenchange", this.handleFullscreenChange);
    document.addEventListener("mozfullscreenchange", this.handleFullscreenChange);
    document.addEventListener("MSFullscreenChange", this.handleFullscreenChange);
  },
  provide() {
    return {
      fullScreen: this.fullScreen,
      exitScreen: this.exitScreen,
    };
  },
  mounted() {
    // 获取权限传给widget
    this.authorities = localStorage.getItem("authorities")
      ? JSON.parse(sessionStorage.getItem("authorities"))
      : {};
    if (localStorage.getItem("selectAppInfo")) {
      this.selectAppInfo = JSON.parse(localStorage.getItem("selectAppInfo"));
    }
    /* 监听全屏 开始*/
    // 监听mq消息
    const _this = this;
    this.$EventBus.$on("fullScreen", function (value) {
      _this.fullScreen(value);
    });
    this.$EventBus.$on("exitScreen", function (value) {
      _this.exitScreen(value);
    });
    /* 监听全屏 结束*/
  },
  methods: {
    ...mapMutations([
      "SET_PAGE_DATAAll",
      "SET_PAGE_DATAPROPERTIES",
      "SET_PAGE_EVENT",
    ]),
    // 将 global 中相对路径的 url() 规范化为绝对路径，兼容 baseUrl 不含 host 的部署环境
    normalizeThemeGlobal(global) {
      if (!global) return global;
      const result = Object.assign({}, global);
      const bgImg = result['--kanban--page--backgroundImage'];
      if (bgImg) {
        result['--kanban--page--backgroundImage'] = bgImg.replace(
          /url\((?!['"]?https?:\/\/)(?!['"]?\/)/gi,
          `url(${window.location.origin}/`
        );
      }
      return result;
    },
    handleFullscreenChange() {
      if (
        !document.fullscreenElement &&
        !document.webkitIsFullScreen &&
        !document.mozFullScreen &&
        !document.msFullscreenElement
      ) {
        // 通过this.$refs访问元素（确保组件销毁前有效）
        if (this.$refs.pageContent) {
          this.$refs.pageContent.style.height = "90vh";
        }
      }
    },
    // 获取槽位树
    async loadPublishedPages(name, pageId) {
      let app = JSON.parse(localStorage.getItem("selectAppInfo") || "null");
      if (pageId) {
        const { result } = await this.$api.getPage(pageId);
        if (!result?.appId) throw new Error("Missing page");
        if (app?.id !== result.appId) {
          const apps = await this.$api.getAppList({ page: 0, size: 10000, isRelease: true, type: 1 });
          const owner = apps.result?.find(item => item.id === result.appId);
          if (!owner) throw new Error("Missing application");
          app = Object.assign({ id: owner.id, name: owner.name }, owner.stats);
        }
      }
      if (!app?.id) throw new Error("Missing application");
      const response = await this.$api.getPageList({
        page: 0,
        size: 10000,
        name: name,
        disableSelect: true,
        isRemove: false,
        appId: app.id,
        type: 1,
      });
      if (pageId && !response.result?.some(item => item.id === pageId && !item.disabled)) {
        throw new Error("Unavailable published page");
      }
      return { response, app };
    },
    init(name) {
      const pageId = this.$route.params.pageId;
      this.pageUnavailable = false;
      this.pageloading = true;
      this.selectlayout = {};
      this.loadPublishedPages(name, pageId)
        .then(
          ({ response, app }) => {
            if (this.$route.params.pageId !== pageId) return;
            const { code, result } = response;
            if (code == 0) {
              if (result && Array.isArray(result) && result.length > 0) {
                this.pageList = result.filter((item) => item.disabled == false);
                const wanted = pageId || getPageId();
                this.selectpageObj = this.pageList.find(item => item.id === wanted) || this.pageList[0];
                this.selectAppInfo = app;
                localStorage.setItem("selectAppInfo", JSON.stringify(app));
                setPageId(this.selectpageObj.id);
                window.__kanbanAppId = this.selectpageObj.appId || "";
                if (String(this.$route.params.pageId || "") !== String(this.selectpageObj.id)) {
                  this.$router.replace({ path: appPath(this.selectpageObj.id), query: this.$route.query });
                }
                /* 设定主题 开始*/
                const appThemeId = app.themeId;
                const pageThemeId = this.selectpageObj.options.themeId;
                if (pageThemeId) {
                  // 当前页面选择的有主题时
                  const matched = this.themeList.filter(item => item.id == pageThemeId)[0];
                  this.themeInfo = matched ? { ...matched, global: this.normalizeThemeGlobal(matched.global) } : this.themeInfo;
                } else if (appThemeId) {
                  const matched = this.themeList.filter(item => item.id == appThemeId)[0];
                  this.themeInfo = matched ? { ...matched, global: this.normalizeThemeGlobal(matched.global) } : this.themeInfo;
                }
                /* 设定主题 结束*/
                this.pagestyle = this.selectpageObj.styles;
                this.pagestylestr =
                  "padding-top:" +
                  this.pagestyle.padding +
                  "px;" +
                  "padding-left:" +
                  this.pagestyle.padding +
                  "px;" +
                  "padding-right:" +
                  this.pagestyle.padding +
                  "px;";
                this.getlayoutbypageid();
                this.getPageAllEvent();
              } else {
                this.pageList = [];
                this.selectpageObj = {};
                window.__kanbanAppId = "";
                this.themeInfo = {
                  global: {
                    '--kanban--page--background': "#e4e7ed",
                    '--kanban--panel--background': "#fff",
                  }
                };
              }
            }
            // setTimeout(() => {
            this.pageloading = false;
            // }, 500);
          },
          () => {
            if (this.$route.params.pageId !== pageId) return;
            this.pageUnavailable = Boolean(pageId);
            this.pageList = [];
            this.selectpageObj = {};
            window.__kanbanAppId = "";
            this.themeInfo = {
              global: {
                '--kanban--page--background': "#e4e7ed",
                '--kanban--panel--background': "#fff",
              }
            };
            this.pageloading = false;
          }
        );
    },
    // 通过页面取槽位树
    getlayoutbypageid() {
      const pageId = this.selectpageObj.id;
      this.pageheader = [];
      this.pageloading = true;
      this.$api
        .getPanelByPageId({
          id: this.selectpageObj.id,
          idType: "page",
          view: "tree",
          type: 1,
        })
        .then(
          (res) => {
            const { code, message, result } = res;
            if (pageId !== this.$route.params.pageId) return;
            if (code == 0) {
              if (result) {
                this.setwidgetdata(result);
                this.selectlayout = Object.assign({}, result);
              } else {
                this.selectlayout = {};
              }
              setTimeout(() => {
                this.pageloading = false;
              }, 500);
            }
          },
          (err) => {
            this.pageloading = false;
            this.selectlayout = {};
          }
        );
    },
    // 获取页面所有的event和workflow关系
    getPageAllEvent() {
      this.$api
        .getEventByPageId({
          page: 1,
          size: 10000,
          eventName: "",
          pageId: this.selectpageObj.id,
          appId: this.selectpageObj.appId,
          widgetId: "",
        })
        .then(
          (res) => {
            const { code, message, result } = res;
            if (code == 0) {
              if (result) {
                const enentObj = {};
                result.forEach((item) => {
                  enentObj[
                    item.target.widgetId + "_" + item.eventName
                  ] = Object.assign({}, item);
                });
                this.SET_PAGE_EVENT(enentObj);
              }
            }
          },
          (err) => {
            console.log("获取事件数据失败", err);
          }
        );
    },
    // 递归函数构造widget的头部功能组件数据和属性数据
    setwidgetdata(wdata) {
      let pageDataControls = Object.assign({}, this.pageDataControls);
      let pageDataProperties = Object.assign({}, this.pageDataProperties);
      if (wdata.components && wdata.components.length > 0) {
        wdata.components.forEach((witem, index) => {
          pageDataControls = Object.assign(
            pageDataControls,
            witem.controls ? witem.controls : {}
          );
          pageDataProperties = Object.assign(
            pageDataProperties,
            witem.properties ? witem.properties : {}
          );
        });
        this.SET_PAGE_DATAAll(pageDataControls);
        this.SET_PAGE_DATAPROPERTIES(pageDataProperties);
      }
      if (wdata.children && wdata.children.length > 0) {
        wdata.children.forEach((child) => {
          if (child) this.setwidgetdata(child);
        });
      } else {
        // 递归出口
        return;
      }
    },
    // 点击按钮弹出右侧抽屉
    selectpage() {
      this.showselectpage = true;
    },
    // 关闭选择页面抽屉弹窗
    hideselectpage(drawdata) {
      // console.log("传过来的是什么", drawdata);
      this.showselectpage = false;
      this.$router.push({ path: appPath(drawdata.id) });
    },
    //全屏
    fullScreen() {
      if (screenfull.isEnabled) {
        screenfull.request(this.$refs.pageContent);
      }
    },
    //退出全屏
    exitScreen() {
      if (screenfull.isEnabled) {
        screenfull.exit(this.$refs.pageContent);
      }
    },
    /* 动态组件 开始*/
    widgetLoaded(widget) {
      // console.log("执行了123", this.currentwidegetid);
      const widgetdata = widget.widgetdata ? widget.widgetdata : [];
      const id = widget.id;
      const widgetevent = widget.widgetevent;
      // const pageDataControls = Object.assign({}, this.pageDataControls);
      const pageDataControls = {};
      if (pageDataControls[id] != undefined) {
        let pageheaderobj = {};
        // 刷新页面时不需要zai
        widgetdata.forEach((item) => {
          const data = Object.assign({}, item);
          data.widgetId = id;
          data.show = pageDataControls[id][item.uniqueName];
          pageheaderobj[id + "_" + item.uniqueName] = data;
          // this.pageheader.push(data);
        });
        this.pageheader = Object.values(pageheaderobj);
      } else {
        let pageheaderobj = {};
        // 将组件拖入进来
        pageDataControls[id] = {};
        widgetdata.forEach((item) => {
          const data = Object.assign({}, item);
          data.widgetId = id;
          pageDataControls[id][item.uniqueName] = item.show;
          // this.pageheader.push(data);
          pageheaderobj[id + "_" + item.uniqueName] = data;
        });
        this.pageheader = Object.values(pageheaderobj);
      }
      // 将存储在page头部的功能属性数据存储到vuex中（其实可存可不存）
      this.SET_PAGE_DATAAll(pageDataControls);
      // 拿到头部功能组件挨个的注册到eventbus
      if (widgetevent && widgetevent.length == 0) return;
      widgetevent
        ? widgetevent.forEach((eitem) => {
          this.widgeteventbus[id + "_" + eitem.evevtname] = eitem.sign;
        })
        : "";
    },
    // 头部功能组件点击
    eventBus(id, wventname) {
      this.$refs.preview.eventBus(id, wventname);
    },
    /* 动态组件 结束*/
    // widget传递消息到mq
  },
  computed: {
    ...mapState({
      pageDataControls: (state) => state.widgets.pageDataControls,
      pageDataProperties: (state) => state.widgets.pageDataProperties,
      themeList: (state) => state.widgets.themeList,
    }),
    showPageChrome() {
      const opt = this.selectpageObj && this.selectpageObj.options;
      return !!(opt && opt.isShowHeader);
    },
  },
  watch: {
    "$route.params.pageId": {
      immediate: true,
      handler() {
        this.init();
      },
    },
    rabitMsg: function (newVal) {
      // console.log("拿到的mq消息", new Date(), this.rabitMsg);
      for (let key in this.widgeteventbus) {
        // console.log(this.widgeteventbus[key], "地图id");
        if (this.rabitMsg.mapId == this.widgeteventbus[key]) {
          this.$EventBus.$emit(key, this.rabitMsg);
        } else if (this.widgeteventbus[key] == null) {
          this.$EventBus.$emit(key, this.rabitMsg);
        }
      }
    },
  },
  beforeDestroy() {
    //移除监听事件"aMsg"
    for (let key in this.widgeteventbus) {
      this.$EventBus.$off(key);
    }
    this.$EventBus.$off("fullScreen");
    this.$EventBus.$off("exitScreen");
    document.removeEventListener("fullscreenchange", this.handleFullscreenChange);
    document.removeEventListener("webkitfullscreenchange", this.handleFullscreenChange);
    document.removeEventListener("mozfullscreenchange", this.handleFullscreenChange);
    document.removeEventListener("MSFullscreenChange", this.handleFullscreenChange);
  },
  props: ["rabitMsg", "MQState", "MQCount"],
};
</script>
<style scoped lang="scss">
.pagevue {
  height: 100%;
  text-align: left;
  width: 100%;

  .pagetop {
    width: 100%;
    height: 59px;
    padding: 0 10px;

    .pagetop_com {
      display: flex;
      align-items: center;
      height: 100%;
      width: 400px;

      .page_text {
        height: 40px;
        padding-left: 10px;
        line-height: 40px;
        font-size: 16px;
        background-color: #fff;
        width: 280px;
      }

      .pagetop_icon {
        height: 39px;
        width: 39px;
        line-height: 39px;
        text-align: center;
        font-size: 25px;
        background-color: #fff;
        cursor: pointer;

        i {
          font-size: 25px;
        }
      }
    }
  }

    .pagecomment {
    width: 100%;
    height: 100%;

    .pagevuenav {
      display: flex;
      align-items: center;
      background-color: #dce1e9;
      height: 70px;
      max-height: 8%;
      width: 100%;

      .top_componet {
        background-color: #fff;
        display: flex;
        align-items: center;
        height: 100%;
        width: 50%;
      }

      .top_icon {
        background-color: #fff;
        height: 100%;
        width: 50%;
        display: flex;
        align-items: center;
        justify-content: flex-end;

        .top_fullscreen {
          width: 40px;
          height: 40px;
          line-height: 40px;
          text-align: center;
          background-color: #dce1e9;
          margin-right: 10px;
          cursor: pointer;

          i {
            font-size: 25px;
          }
        }
      }
    }

    .pagevueconment {
      background-color: var(--kanban--page--background);
      background-image: var(--kanban--page--backgroundImage);
      background-size: cover;
      height: 92%;
      width: 100%;
    }

    .pagenocomment {
      height: 92%;
      line-height: 50vh;
      width: 100%;
      text-align: center;
      font-size: 30px;
    }
  }
}

@media (max-width: 412px) {
  .pagevue {
    height: calc(100% - 109PX);
  }
}
</style>
