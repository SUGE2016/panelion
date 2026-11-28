<template>
  <div class="layout_medal">
    <el-dialog :title="widgetsdialog.title" :visible.sync="showwidgetdialog">
      <!-- 抽屉主体 -->
      <component
        ref="dialog_drawer"
        :is="widgetsdialog.bodyelement"
        :id="widgetsdialog.widgetId"
      ></component>

      <div slot="footer" class="dialog-footer" v-if="widgetsdialog.ishowfoot">
        <el-button @click="cancel(false)" class="canelbutton">取 消</el-button>
        <el-button type="primary" @click="ok()" class="okbutton"
          >确 定</el-button
        >
      </div>
    </el-dialog>
  </div>
</template>

<script>
export default {
  name: "WidgetDialog",
  data() {
    return {
      showwidgetdialog: false,
      widgetsdialog: {
        title: null,
        ishowfoot: null,
        bodyelement: null,
        widgetId: null,
        dialoginit: null,
        data: null,
        okevent: null,
      }, //widget要传给主框架的抽屉中的数据
    };
  },
  mounted() {
    // 监听widget传给主框架弹框的事件
    const _this = this;
    this.$EventBus.$on("getwidgetdialog", function (value) {
      _this.getwidgetdialog(value);
    });
    // 计算widget的基础font-size
  },
  props: [],
  methods: {
    // widget传递弹框数据给主框架
    getwidgetdialog(dialogdata) {
      this.widgetsdialog = Object.assign({}, dialogdata);
      this.showwidgetdialog = true;
      console.log("拿到的数据", dialogdata);
      //   处理传递过来的数据
      this.$nextTick(() => {
        if (dialogdata.dialoginit) {
          this.$refs.dialog_drawer[dialogdata.dialoginit](dialogdata.data);
        }
      });
    },
    cancel(type) {
      this.showwidgetdialog = false;
      this.widgetsdialog = Object.assign({}, {});
    },
    ok() {
        // 点击ok要关闭抽屉
      this.cancelForm();
      // 触发widget中的事件
      this.$EventBus.$emit(
        this.widgetsdialog.widgetId + "_" + this.widgetsdialog.okevent
      );
    },
  },
  watch: {},
  beforeDestroy() {
    this.$EventBus.$off('getwidgetdialog');
    this.$EventBus.$off(
      this.widgetsdialog.widgetId + "_" + this.widgetsdialog.okevent
    );
  },
};
</script>

<style lang="scss" scoped>
.layout_medal {
  text-align: left;
  ::v-deep {
    .el-input__inner {
      height: 5vh !important;
    }
    .el-input-number .el-input__inner {
      text-align: left !important;
    }
  }
}
.canelbutton {
  width: 20%;
  height: 50px;
  background-color: #dce1e9;
  border-radius: 0px !important;
}
.okbutton {
  width: 20%;
  height: 50px;
  background-color: #183560;
  color: #fff;
  border-radius: 0px !important;
}
</style>
