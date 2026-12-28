<template>
  <div class="table" :style="`background-color:${config.background}`">
    <el-card class="box-card" :shadow="config.shadow" v-loading="loading">
      <template v-if="config.showHeader" #header>
        <div class="clearfix">
          <span>{{ config.title }}</span>
          <el-button @click="buttonClick" link type="primary">{{ config.buttonLabel }}</el-button>
        </div>
      </template>
      <div class="cardBody">
        <div v-for="item in config.options" :key="item.id" class="itemStyle"
          :style="{ width: item.width, height: item.height }">
          <template v-if="item.type == 'img'">
            <img :src="item.img" alt="" class="item-img">
            <div class="item-style">
              <p v-for="(value, key) in item.data" :key="key" class="item-body">
                <span class="key">{{ key }}：</span>
                <span class="value">{{ value }}</span>
              </p>
            </div>
          </template>
          <template v-if="item.type == 'button'">
            <el-button style="width:100%;height:100%" type="primary" @click="buttonClick">{{ item.button }}</el-button>
          </template>
          <template v-if="item.type == 'info'">
            <div class="info-item">
              <p style="font-weight: bold;">{{ item.title }}</p>
              <p>{{ item.content }}</p>
            </div>
          </template>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script>
import { ElCard } from "element-plus/es/components/card/index.mjs";
import "element-plus/es/components/card/style/css.mjs";
import { ElButton } from "element-plus/es/components/button/index.mjs";
import "element-plus/es/components/button/style/css.mjs";
import { vLoading } from "element-plus/es/components/loading/index.mjs";
import "element-plus/es/components/loading/style/css.mjs";
import setCard from "./baseWidget/card/Modal/setCard.vue";
import { emitEvent, listenResults, listenRefresh, readProperties } from "./hostBridge";
export default {
  name: "B_Card",
  data() {
    return {
      /* widget自己的数据 开始*/
      config: {
        showHeader: false,//是否显示卡片
        title: null,//卡片头部标题
        buttonLabel: null,//卡片操作按钮
        shadow: "always",//设置阴影显示时机
        background: null,//卡片背景颜色
        options: null,//卡片背景颜色
      },
      loading: false, //卡片数据loading
      /* widget自己的数据 结束*/
      basefontsize: null, //widget的基本字体大小
      functionalZone: [], //传给主框架的头部功能组件
      attribute: [
        {
          customized: true,
          element: setCard,
          label: "设置卡片",
        },
      ], //传给主框架的属性数据
      widgetEventBus: [], //需要主框架注册的监听的事件
      widgetrouterevent: [
        {
          evevtname: "init",
          type: "workflow",
        },
        {
          evevtname: "click",
          type: "workflow",
        },
      ], //需要主框架注册的监听的路由跳转事件事件
      unbindResults: null,
      unbindRefresh: null,
      loadingTimer: null,
    };
  },
  components: { ElCard, ElButton },
  directives: { loading: vLoading },
  created() {
    // 获取权限
    // 根据保存的widget属性判断执行什么
    if (
      readProperties(this.id) &&
      readProperties(this.id).config
    ) {
      this.config = readProperties(this.id)["config"]
        ? Object.assign({}, readProperties(this.id)["config"])
        : {
          showHeader: false,//是否显示卡片
          title: null,//卡片头部标题
          buttonLabel: null,//卡片操作按钮
          shadow: "always",//设置阴影显示时机
          background: null,//卡片背景颜色
          options: null,//卡片背景颜色
        };
      const options = this.config.options;
      this.config.options = typeof options === "string" && options ? JSON.parse(options) : options || [];
      this.widgetInit();
    }
  },
  mounted() {
    this.$emit("init", {
      widgetdata: this.functionalZone,
      id: this.id,
      widgetevent: this.widgetEventBus,
      widgetrouterevent: this.widgetrouterevent,
    });
    // 结果只从宿主来：init / data 结果 + 属性面板配的 listen；refresh 由宿主按 widgetId 推
    this.unbindResults = listenResults(this.id, ["init", "data", this.listen], (name, payload) => this.onResult(payload));
    this.unbindRefresh = listenRefresh([this.id], this.refresh);
  },
  computed: {
  },
  props: ["id", "widgetstate", "pageId", "listen"],
  methods: {
    // 主框架点击编辑触发widget事件
    getEditComponents() {
      return this.attribute;
    },
    // 发 init 事件请求数据；绑了 handler 才会真正提交，结果走 onResult
    widgetInit() {
      if (this.widgetstate) return;
      this.loading = true;
      emitEvent(this.id, "init");
      // 没有 handler 回结果时不能一直转圈
      clearTimeout(this.loadingTimer);
      this.loadingTimer = setTimeout(() => { this.loading = false; }, 3000);
    },
    // 点击卡片按钮
    buttonClick() {
      if (this.widgetstate) return;
      emitEvent(this.id, "click");
    },
    // 结果：数组 → 整体替换 options；{ options } 同上；普通对象 → 按 key 填 info 项的 content
    onResult(payload) {
      this.loading = false;
      if (payload === undefined || payload === null) return;
      const list = Array.isArray(payload) ? payload : Array.isArray(payload.options) ? payload.options : null;
      if (list) {
        this.config.options = list;
        return;
      }
      if (typeof payload === "object" && Array.isArray(this.config.options)) {
        this.config.options = this.config.options.map((item) => {
          if (item.type == "info" && item.key in payload) item.content = payload[item.key];
          return item;
        });
      }
    },
    // 监听刷新
    refresh() {
      this.widgetInit();
    },
  },
  watch: {},
  beforeUnmount() {
    if (this.unbindResults) this.unbindResults();
    if (this.unbindRefresh) this.unbindRefresh();
    clearTimeout(this.loadingTimer);
  },
};
</script>

<style lang="scss" scoped>
.table {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  flex-direction: column;

  .box-card {
    width: 100%;
    height: 100%;

    .clearfix {
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    :deep(.el-card__body) {
      width: 100% !important;
      height: calc(100% - 80px) !important;
    }

    .cardBody {
      width: 100%;
      height: 100%;
      display: flex;
      align-items: center;
      align-content: flex-start;
      flex-wrap: wrap;
      justify-content: flex-start;
      overflow: auto;

      .itemStyle {
        margin: 0px 10px 10px 0;

        .info-item {
          text-align: left;
        }

        .item-img {
          width: 100%;
          height: calc(100% - 60px);
        }

        .item-style {
          height: 40px;
          display: flex;
          flex-wrap: wrap;

          .item-body {
            width: 50%;

            .key {
              font-weight: bold;
            }
          }
        }
      }
    }
  }
}
</style>
