<template>
  <div class="dateTimePicker" :style="`background-color:${config.background}`">
    <span class="textButton" v-if="config.label">{{
      config.label
    }}</span>
    <div
      class="searchStyle"
      :style="{ width: Number(config.width) / 192 + 'rem' }"
    >
      <el-date-picker
        style="width: 100%;"
        v-model="value"
        :type="config.type"
        :disabled="config.disabled"
        :clearable="config.clearable"
        :size="controlSize(config.size)"
        :placeholder="config.placeholder"
        align="right"
        value-format="x"
        :value-on-clear="null"
        unlink-panels
        range-separator=""
        start-placeholder="选择开始时间"
        end-placeholder="选择结束时间"
        @change="changeSeach"
      >
      </el-date-picker>
    </div>
  </div>
</template>

<script>
import { ElDatePicker } from "element-plus/es/components/date-picker/index.mjs";
import "element-plus/es/components/date-picker/style/css.mjs";
import setDateTimePicker from "./baseWidget/dateTimePicker/Modal/setDateTimePicker.vue";
import { controlSize, emitEvent, readProperties } from "./hostBridge";
export default {
  name: "B_DateTimePicker",
  data() {
    return {
      /* widget自己的数据 开始*/
      config: {
        key: null,
        label: null, //按钮文案
        disabled: false,
        clearable: true,
        placeholder: null,
        size: null,
        type: "date",
        background: null,
        width: 250,
      },
      value: null, //时间框选择的数据
      /* widget自己的数据 结束*/
      basefontsize: null, //widget的基本字体大小
      functionalZone: [], //传给主框架的头部功能组件
      attribute: [
        {
          customized: true,
          element: setDateTimePicker,
          label: "设置时间框",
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
  components: { ElDatePicker },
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
            key: null,
            label: null, //按钮文案
            disabled: false,
            clearable: true,
            placeholder: null,
            size: null,
            type: "date",
            background: null,
            width: 250,
          };
      if (
        this.config.type == "daterange" ||
        this.config.type == "datetimerange"
      ) {
        // 当没有设置数据源时
        // 获取当天整点的时间戳和当天的后一天整点时间戳
        this.value = [
          new Date().setHours(0, 0, 0, 0) ,
          new Date().setHours(0, 0, 0, 0) + 86400000,
        ];
        this.changeSeach();
        // this.value = [];
      }
    }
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
    controlSize,
    // 主框架点击编辑触发widget事件
    getEditComponents() {
      return this.attribute;
    },
    // change 事件发生
    changeSeach() {
      if (this.widgetstate) return;
      // 页内刷新（B_Table 等按 pageId_refresh 重新拉数）+ 标准 change 事件（绑了 handler 由宿主代提交）
      // Element Plus formats Unix milliseconds as strings. Keep numeric workflow inputs.
      const value = Array.isArray(this.value)
        ? this.value.map(Number)
        : this.value == null || this.value === "" ? null : Number(this.value);
      window.widgetHost?.refreshPage?.(this.id, value);
      emitEvent(this.id, "change", value);
    },
  },
  watch: {},
};
</script>

<style lang="scss" scoped>
.dateTimePicker {
  height: 100%;
  display: flex;
  align-items: center;
  min-height: 35px;
  max-height: 50px;
  .textButton {
    margin-right: 10px;
    color: #081d3b;
  }
  .searchStyle {
    width: 250px;
  }
  :deep(.el-input__inner) {
    border-radius: 0px;
  }
}
</style>
