<template>
  <div class="content">
    <!-------------------------------------------------------------------- 样式 -->
    <el-row class="el-rowTitleStyle">
      <el-col :span="12" class="el-colTitleLabel">样式</el-col>
    </el-row>
    <el-row class="el-rowStyle">
      <!-- Label -->
      <el-col :span="6" class="el-rowLabel">key</el-col>
      <el-col :span="18">
        <el-input v-model="config.key" placeholder="请输入 key"></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">activeText</el-col>
      <el-col :span="18">
        <el-input
          v-model="config.activeText"
          placeholder="请输入选中文案"
        ></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">inactiveText</el-col>
      <el-col :span="18">
        <el-input
          v-model="config.inactiveText"
          placeholder="请输入 未选中文案"
        ></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">activeValue</el-col>
      <el-col :span="18">
        <el-input
          v-model="config.activeValue"
          placeholder="请输入选中值"
        ></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">inactiveValue</el-col>
      <el-col :span="18">
        <el-input
          v-model="config.inactiveValue"
          placeholder="请输入 未选中值"
        ></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">width</el-col>
      <el-col :span="18">
        <el-input-number
          v-model="config.width"
          controls-position="right"
          placeholder="请输入宽度"
          style="width: 100%"
          :min="0"
        ></el-input-number>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Aling</el-col>
      <el-col :span="18">
        <el-select
          v-model="config.align"
          style="width: 100%;"
          clearable
          placeholder="请选择开关 size"
        >
          <el-option
            v-for="item in alignOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          >
          </el-option>
        </el-select>
      </el-col>
      <el-col :span="6" class="el-rowLabel">isFull</el-col>
      <el-col :span="6">
        <el-switch v-model="config.isFull"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Disabled</el-col>
      <el-col :span="6">
        <el-switch v-model="config.disabled"> </el-switch>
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
      }, //按钮的配置
      alignOptions: [
        { label: "start", value: "flex-start" },
        { label: "end ", value: "flex-end" },
      ],
    };
  },
  props: ["id"],
  created() {},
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
