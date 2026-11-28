<template>
  <div class="layout_drawer">
    <el-drawer
      :title="widgetsdrawer.title"
      :before-close="cancelForm"
      :visible.sync="showwidgetdrawer"
      :direction="direction"
      :show-close="false"
      size="25%"
      custom-class="demo-drawer"
      ref="drawer"
    >
      <div class="layout_coment">
        <!-- 抽屉头部 -->

        <!-- 抽屉主体 -->
        <component
          ref="widget_drawer"
          :is="widgetsdrawer.bodyelement"
          :id="widgetsdrawer.widgetId"
        ></component>
        <!-- 抽屉底部 -->
        <div class="drawerfoot" v-if="widgetsdrawer.ishowfoot">
          <el-button @click="cancelForm(false)" class="canelbutton"
            >取 消</el-button
          >
          <el-button
            class="okbutton"
            type="primary"
            @click="ok()"
            :loading="loading"
            >{{ loading ? "提交中 ..." : "确 定" }}</el-button
          >
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script>
export default {
  name: "WidgetDrawer",
  data() {
    return {
      direction: "rtl",
      showwidgetdrawer: false,
      loading: false,
      widgetsdrawer: {
        title: null,
        ishowfoot: null,
        bodyelement: null,
        widgetId: null,
        drawerinit: null,
        data: null,
        okevent: null,
      }, //widget要传给主框架的抽屉中的数据
    };
  },
  mounted() {
    // 监听widget传给主框架抽屉的事件
    const _this = this;
    this.$EventBus.$on("getwidgetdrawer", function (value) {
      _this.getwidgetdrawer(value);
    });
    // 计算widget的基础font-size
  },
  props: [],
  methods: {
    // widget传递抽屉数据给主框架
    getwidgetdrawer(drawerdata) {
      this.widgetsdrawer = Object.assign({}, drawerdata);
      this.showwidgetdrawer = true;
      console.log("拿到的数据", drawerdata);
      //   处理传递过来的数据
      this.$nextTick(() => {
        if (drawerdata.drawerinit) {
          this.$refs.widget_drawer[drawerdata.drawerinit](drawerdata.data);
        }
      });
    },
    cancelForm() {
      this.showwidgetdrawer = false;
      this.widgetsdrawer = Object.assign({}, {});
    },
    ok() {
      // 点击ok要关闭抽屉
      this.cancelForm();
      // 触发widget中的事件
      this.$EventBus.$emit(
        this.widgetsdrawer.widgetId + "_" + this.widgetsdrawer.okevent
      );
    },
  },
  beforeDestroy() {
    this.$EventBus.$off('getwidgetdrawer');
    this.$EventBus.$off(
      this.widgetsdrawer.widgetId + "_" + this.widgetsdrawer.okevent
    );
  },
};
</script>
<style scoped lang="scss">
.layout_drawer {
  text-align: left;
  ::v-deep {
    .el-input__inner {
      height: 4vh !important;
    }
    .el-input-number .el-input__inner {
      text-align: left !important;
    }
    .el-drawer__header {
      font-size: 20px;
      margin-bottom: 0px !important;
    }
  }
}
.sliders {
  display: flex;
  justify-content: flex-start;
  align-items: flex-end;
  width: 100%;
  height: 55px;
  .slider_lable {
    width: 18%;
    text-align: center;
  }
  .slider_com {
    width: 75%;
  }
}
.clearfix:before,
.clearfix:after {
  display: table;
  content: "";
}
.clearfix:after {
  clear: both;
}
.layout_coment {
  display: flex;
  justify-content: space-between;
  flex-direction: column;
  height: 100%;
}
.drawerfoot {
  display: flex;
  justify-content: center;
  margin-bottom: 20px;
  margin-top: 20px;
  .canelbutton {
    width: 40%;
    height: 50px;
    background-color: #dce1e9;
    border-radius: 0px !important;
  }
  .okbutton {
    width: 40%;
    height: 50px;
    background-color: #183560;
    color: #fff;
    border-radius: 0px !important;
  }
}
</style>