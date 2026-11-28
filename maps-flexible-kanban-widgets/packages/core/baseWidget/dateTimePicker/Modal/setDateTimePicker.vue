<template>
  <div class="content">
    <!-------------------------------------------------------------------- 样式 -->
    <el-row class="el-rowTitleStyle">
      <el-col :span="12" class="el-colTitleLabel">样式</el-col>
    </el-row>
    <el-row class="el-rowStyle">
      <!-- Label -->
      <el-col :span="6" class="el-rowLabel">Label</el-col>
      <el-col :span="18">
        <el-input v-model="config.label" placeholder="请输入label"></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">key</el-col>
      <el-col :span="18">
        <el-input v-model="config.key" placeholder="请输入 key"></el-input>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Placeholder</el-col>
      <el-col :span="18">
        <el-input
          v-model="config.placeholder"
          placeholder="请输入 placeholder"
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
      <el-col :span="6" class="el-rowLabel">Size</el-col>
      <el-col :span="18">
        <el-select
          v-model="config.size"
          style="width: 100%;"
          clearable
          placeholder="请选择 size"
        >
          <el-option
            v-for="item in sizeOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          >
          </el-option>
        </el-select>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Type</el-col>
      <el-col :span="18">
        <el-select
          v-model="config.type"
          style="width: 100%;"
          clearable
          placeholder="请选择 Type"
        >
          <el-option
            v-for="item in typeOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          >
          </el-option>
        </el-select>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Clearable</el-col>
      <el-col :span="18">
        <el-switch v-model="config.clearable"> </el-switch>
      </el-col>
      <el-col :span="6" class="el-rowLabel">Disabled</el-col>
      <el-col :span="18">
        <el-switch v-model="config.disabled"> </el-switch>
      </el-col>

      <el-col :span="6" class="el-rowLabel">背景颜色</el-col>
      <el-col :span="18">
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
        label: null, //按钮文案
        disabled: false,
        clearable: true,
        placeholder: null,
        size: null,
        type: "date",
        background: null,
        width: 250,
      }, //按钮的配置
      typeOptions: [
        { label: "year", value: "year" },
        { label: "month", value: "month" },
        { label: "date", value: "date" },
        { label: "week", value: "week" },
        { label: "datetime", value: "datetime" },
        { label: "datetimerange", value: "datetimerange" },
        { label: "daterange", value: "daterange" },
      ],
      sizeOptions: [
        { label: "medium", value: "medium" },
        { label: "small ", value: "small" },
        { label: "mini  ", value: "mini" },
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
              label: null, //按钮文案
              disabled: false,
              clearable: true,
              placeholder: null,
              size: null,
              type: "date",
              background: null,
              width: 250,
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
