<template>
  <div class="content">
    <!-------------------------------------------------------------------- 样式 -->
    <el-row class="el-rowTitleStyle">
      <el-col :span="12" class="el-colTitleLabel">样式</el-col>
    </el-row>
    <el-row class="el-rowStyle">
      <el-col :span="6" class="el-rowLabel">ShowHeader</el-col>
      <el-col :span="6">
        <el-switch v-model="config.showHeader"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">背景颜色</el-col>
      <el-col :span="6">
        <el-color-picker v-model="config.background"></el-color-picker>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Shadow</el-col>
      <el-col :span="18">
        <el-select v-model="config.shadow" style="width: 100%;" clearable placeholder="请选择下拉框 shadow">
          <el-option v-for="item in shadowOptions" :key="item.value" :label="item.label" :value="item.value">
          </el-option>
        </el-select>
      </el-col>
      <el-col :span="6" class="el-rowLabel">ButtonLabel</el-col>
      <el-col :span="18">
        <el-input v-model="config.buttonLabel" placeholder="请输入 buttonLabel"></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Title</el-col>
      <el-col :span="18">
        <el-input v-model="config.title" placeholder="请输入 title"></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">数据源</el-col>
      <el-col :span="18">
        <el-input type="textarea" :rows="2" placeholder="请输入数据源([{'key':1,'value':1}])" v-model="config.options">
        </el-input>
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
        showHeader: false,//是否显示卡片
        title: null,//卡片头部标题
        buttonLabel: null,//卡片操作按钮
        shadow: "always",//设置阴影显示时机
        background: null,//卡片背景颜色
        options: null,//卡片背景颜色
      }, //按钮的配置
      shadowOptions: [
        { label: "always", value: "always" },
        { label: "hover", value: "hover" },
        { label: "never", value: "never" },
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
            showHeader: false,//是否显示卡片
            title: null,//卡片头部标题
            buttonLabel: null,//卡片操作按钮
            shadow: "always",//设置阴影显示时机
            background: null,//卡片背景颜色
            options: null,//卡片背景颜色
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
