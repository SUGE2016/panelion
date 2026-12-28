<template>
  <div class="table" :style="`background-color:${config.background}`">
    <div class="tableHeader" :style="config && config.isRefresh && !config.title ? 'justify-content: end;' : ''">
      <span>{{ config.title }}</span>
      <button v-if="config.isRefresh" type="button" class="titleIcon" aria-label="刷新" @click="refresh()">↻</button>
    </div>
    <el-table v-loading="loading" :data="tableData" :stripe="config.stripe" :border="config.border" :size="controlSize(config.size)"
      :show-header="config.showHeader" :highlight-current-row="config.highlightCurrentRow" @row-click="rowClick"
      @selection-change="handleSelectionChange" style="width: 100%" height="100%">
      <el-table-column type="selection" width="50" v-if="config.isSelection">
      </el-table-column>
      <el-table-column :prop="item.prop" :label="item.label" v-for="item in tableColumn" :key="item.prop">
      </el-table-column>
    </el-table>
  </div>
</template>

<script>
import { ElTable, ElTableColumn } from "element-plus/es/components/table/index.mjs";
import "element-plus/es/components/table/style/css.mjs";
import { vLoading } from "element-plus/es/components/loading/index.mjs";
import "element-plus/es/components/loading/style/css.mjs";
import setTable from "./baseWidget/table/Modal/setTable.vue";
import { controlSize, emitEvent, listenResults, listenRefresh, readProperties } from "./hostBridge";
export default {
  name: "B_Table",
  data() {
    return {
      /* widget自己的数据 开始*/
      config: {
        title: null,
        stripe: false,
        border: false,
        size: null,
        showHeader: true,
        highlightCurrentRow: false,
        background: null,
        isRowClickNmae: false,
        isRefresh: false,
        isSelection: false,//是否出现选择
      },
      tableData: [
        // { name: "name", age: "12" },
        // { name: "姓名", age: "13" },
      ], //表格数据
      tableColumn: [], //表格表头数据：由结果 { tableColumn } 下发
      search: {}, //表格查询的数据
      loading: false, //表格查询的数据
      multipleSelection: [],//已经选择的数据
      /* widget自己的数据 结束*/
      basefontsize: null, //widget的基本字体大小
      functionalZone: [], //传给主框架的头部功能组件
      attribute: [
        {
          customized: true,
          element: setTable,
          label: "设置表格",
        },
      ], //传给主框架的属性数据
      widgetEventBus: [], //需要主框架注册的监听的事件
      widgetrouterevent: [
        {
          evevtname: "init",
          type: "workflow",
        },
        {
          evevtname: "rowClick",
          type: "workflow",
        },
        {
          evevtname: "selection",//选择表格中的选项时
          type: "workflow",
        },
      ], //需要主框架注册的监听的路由跳转事件事件
      unbindResults: null,
      unbindRefresh: null,
      loadingTimer: null,
    };
  },
  components: { ElTable, ElTableColumn },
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
          stripe: false,
          border: false,
          size: null,
          showHeader: true,
          highlightCurrentRow: false,
          background: null,
          isRowClickNmae: false,
          isRefresh: false,
          isSelection: false,//是否出现选择
        };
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
    // 结果只从宿主来：init 结果 + 属性面板配的 listen；rowClick 结果用于联动查询；refresh 由宿主按 widgetId / pageId 推
    this.unbindResults = listenResults(this.id, ["init", "rowClick", this.listen], (name, payload) => {
      if (name === "rowClick") this.watchRowClick(payload);
      else this.onResult(payload);
    });
    this.unbindRefresh = listenRefresh([this.id, this.pageId], this.refresh);
  },
  computed: {
  },
  props: ["id", "widgetstate", "pageId", "listen"],
  methods: {
    controlSize,
    // 主框架点击编辑触发widget事件
    getEditComponents() {
      return this.attribute;
    },
    // 发 init 事件请求数据，查询条件（含时间范围）登记成元件当前值供 handler inputs 取用；结果走 onResult
    widgetInit(params) {
      if (this.widgetstate) return;
      const query = Object.assign({}, this.search);
      if (Array.isArray(params) && params.length === 2) {
        const time = this.convertTimestamps(params);
        query.start_time = time[0];
        query.end_time = time[1];
      }
      this.loading = true;
      emitEvent(this.id, "init", query);
      // 没有 handler 回结果时不能一直转圈
      clearTimeout(this.loadingTimer);
      this.loadingTimer = setTimeout(() => { this.loading = false; }, 3000);
    },
    // 结果：{ tableData, tableColumn }（对象或数组均可）；纯数组视作 tableData
    onResult(value) {
      this.loading = false;
      if (!value) return;
      if (Array.isArray(value)) {
        this.tableData = value;
        return;
      }
      if (value.tableData) this.tableData = Object.values(value.tableData);
      if (value.tableColumn) this.tableColumn = Object.values(value.tableColumn);
    },
    // 点击表格某一行触发
    rowClick(rowData) {
      if (this.widgetstate && !this.config.isRowClickNmae) return;
      emitEvent(this.id, "rowClick", rowData);
    },
    // 监听 点击某一行数据
    watchRowClick(value) {
      if (this.widgetstate) return;
      this.search = Object.assign({}, value);
      this.widgetInit();
    },
    // 选择表格选项
    handleSelectionChange(val) {
      if (this.widgetstate) return;
      this.multipleSelection = val;
      emitEvent(this.id, "selection", val);
    },
    // 监听刷新
    refresh(data) {
      this.widgetInit(data);
    },
    convertTimestamps(timestampArray) {
      // 检查输入是否为包含两个元素的数组
      if (!Array.isArray(timestampArray) || timestampArray.length !== 2) {
        throw new Error('请传入包含两个时间戳的数组');
      }
      // 定义格式化函数
      function formatTimestamp(timestamp) {
        // 处理可能的秒级时间戳（如果小于1e12，则认为是秒级，转换为毫秒级）
        if (timestamp < 1e12) {
          timestamp *= 1000;
        }
        const date = new Date(timestamp);
        // 获取各个时间部分并补零
        const year = date.getFullYear();
        const month = String(date.getMonth() + 1).padStart(2, '0');
        const day = String(date.getDate()).padStart(2, '0');
        const hours = String(date.getHours()).padStart(2, '0');
        const minutes = String(date.getMinutes()).padStart(2, '0');
        const seconds = String(date.getSeconds()).padStart(2, '0');

        // 拼接成yyyyMMddHHmmss格式
        return `${year}${month}${day}${hours}${minutes}${seconds}`;
      }
      // 转换数组中的两个时间戳
      return timestampArray.map(timestamp => formatTimestamp(timestamp));
    }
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
  height: 100%;
  display: flex;
  align-items: center;
  flex-direction: column;

  .tableHeader {
    width: 100%;
    height: 30px;
    display: flex;
    align-items: center;
    justify-content: space-between;

    span {
      font-size: 14px;
      font-weight: bold;
    }

    .titleIcon {
      border: 0;
      background: transparent;
      cursor: pointer;
      font-size: 16px;
    }
  }
}
</style>
