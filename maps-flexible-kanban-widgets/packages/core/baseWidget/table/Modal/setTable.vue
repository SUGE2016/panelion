<template>
  <div class="content">
    <!-------------------------------------------------------------------- 样式 -->
    <el-row class="el-rowTitleStyle">
      <el-col :span="12" class="el-colTitleLabel">样式</el-col>
    </el-row>
    <el-row class="el-rowStyle">
      <el-col :span="6" class="el-rowLabel">size</el-col>
      <el-col :span="18">
        <el-select v-model="config.size" style="width: 100%;" clearable placeholder="请选择下拉框 size">
          <el-option v-for="item in sizeOptions" :key="item.value" :label="item.label" :value="item.value">
          </el-option>
        </el-select>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Title</el-col>
      <el-col :span="18">
        <el-input v-model="config.title" placeholder="请输入 title"></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">斑马纹Table</el-col>
      <el-col :span="6">
        <el-switch v-model="config.stripe"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Border</el-col>
      <el-col :span="6">
        <el-switch v-model="config.border"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">ShowHeader</el-col>
      <el-col :span="6">
        <el-switch v-model="config.showHeader"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">高亮选中</el-col>
      <el-col :span="6">
        <el-switch v-model="config.highlightCurrentRow"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">点击某行</el-col>
      <el-col :span="6">
        <el-switch v-model="config.isRowClickNmae"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">刷新按钮</el-col>
      <el-col :span="6">
        <el-switch v-model="config.isRefresh"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">选择</el-col>
      <el-col :span="6">
        <el-switch v-model="config.isSelection"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">背景颜色</el-col>
      <el-col :span="6">
        <el-color-picker v-model="config.background"></el-color-picker>
      </el-col>
    </el-row>
  </div>
</template>
<script>
import { readProperties } from "../../../hostBridge";
export default {
  data() {
    return {
      loading: false,
      config: {
        stripe: false,
        border: false,
        size: null,
        showHeader: true,
        highlightCurrentRow: false,
        background: null,
        isRowClickNmae: false,
        isRefresh: false,
        isSelection: false,//是否出现选择
      }, //按钮的配置
      sizeOptions: [
        { label: "medium", value: "medium" },
        { label: "small ", value: "small" },
        { label: "mini  ", value: "mini" },
      ],
    };
  },
  props: ["id"],
  created() { },
  computed: {
  },
  mounted() {
    this.close();
  },
  methods: {
    // 清空目前数据
    close() {
      if (
        readProperties(this.id)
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
      }
    },
    submit() {
      const data = {
        config: Object.assign({}, this.config),
      };
      return data;
    },
  },
};
</script>
<style lang="scss" scoped>
.content {
  margin-bottom: 20px;
  width: 100%;
  font-size: 20px;

  .el-rowTitleStyle {
    width: 100%;

    // padding-right: 40px;
    .el-colTitleLabel {
      height: 37px;
      font-size: 16px;
      color: #364a68;
      display: flex;
      align-items: center;
      margin: 5px 0;
    }

    .iconSize {
      font-size: 25px;
    }
  }

  .el-rowStyle {
    min-height: 50px;
    line-height: 50px;
    background-color: #f1f4f8;
    padding-bottom: 10px;
    padding-right: 10px;

    .el-rowLabel {
      font-size: 14px;
      color: #364a68;
      text-align: center;
    }
  }
}
</style>
