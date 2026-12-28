<template>
  <div :style="`background-color:${config.background};justify-content:${config.align};`
    " class="switch">
    <el-switch :class="{ 'full-switch': config.isFull }" :disabled="config.disabled" :width="Number(config.width) || 40"
      :active-text="config.activeText" :inactive-text="config.inactiveText" :active-value="config.activeValue ?? true"
      :inactive-value="config.inactiveValue ?? false" v-model="switchValue" @change="switchChange">
    </el-switch>
  </div>
</template>

<script>
import { ElSwitch } from "element-plus/es/components/switch/index.mjs";
import "element-plus/es/components/switch/style/css.mjs";
import setSwitch from "./Modal/setSwitch.vue";
import { emitEvent, readProperties } from "../../hostBridge";
export default {
  name: "B_Switch",
  data() {
    return {
      /* widget自己的数据 开始*/
      config: {
        key: null,
        disabled: false,
        isFull: false,
        width: null,
        activeText: null,
        inactiveText: null,
        activeValue: null,
        inactiveValue: null,
        background: null,
        align: null,
      },
      switchValue: null,
      /* widget自己的数据 结束*/
      basefontsize: null, //widget的基本字体大小
      functionalZone: [], //传给主框架的头部功能组件
      attribute: [
        {
          customized: true,
          element: setSwitch,
          label: "设置输入框",
        },
      ], //传给主框架的属性数据
      widgetEventBus: [], //需要主框架注册的监听的事件
      widgetrouterevent: [
        {
          evevtname: "change",
          type: "workflow",
        },
      ], //需要主框架注册的监听的路由跳转事件事件
    };
  },
  components: { ElSwitch },
  created() {
    // 获取权限
    // this.getAuthorities();
    // 根据保存的widget属性判断执行什么
    if (
      readProperties(this.id) &&
      readProperties(this.id).config
    ) {
      this.config = readProperties(this.id)["config"]
        ? Object.assign({}, readProperties(this.id)["config"])
        : {
          key: null,
          disabled: false,
          isFull: false,
          width: 40,
          activeText: null,
          inactiveText: null,
          activeValue: null,
          inactiveValue: null,
          background: null,
          align: null,
        };
    }
    this.switchValue = this.config.inactiveValue ?? false;
  },
  mounted() {
    this.$emit("init", {
      widgetdata: this.functionalZone,
      id: this.id,
      widgetevent: this.widgetEventBus,
      widgetrouterevent: this.widgetrouterevent,
    });
  },
  computed: {
  },
  props: ["id", "widgetstate", "pageId"],
  methods: {
    // 主框架点击编辑触发widget事件
    getEditComponents() {
      return this.attribute;
    },
    // 开关切换
    switchChange() {
      if (this.widgetstate) return;
      if (this.config.isFull) {
        window.widgetHost?.setFullscreen?.(this.id, this.switchValue === (this.config.activeValue ?? true));
      } else {
        const value =
          this.switchValue == "true"
            ? true
            : this.switchValue == "false"
              ? false
              : this.switchValue;
        // 登记当前值并发 change 事件；由宿主按页面绑定代为提交
        emitEvent(this.id, "change", value);
      }
    },
  },
  watch: {},
};
</script>

<style lang="scss" scoped>
.switch {
  height: 100%;
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: flex-start;
  min-height: 35px;
  max-height: 50px;

  .full-switch {
    padding: 10px;
    font-size: 18px;
    width: 120px;
    height: 50px;
    background-color: #9DA8B9;
    display: flex;
    align-items: center;
    justify-content: space-around;

    :deep(.el-switch__label.is-active) {
      color: #fff;
      font-size: 18px;
    }
    :deep(.el-switch__core) {
      width: 40px !important;
    }
  }
}
</style>
