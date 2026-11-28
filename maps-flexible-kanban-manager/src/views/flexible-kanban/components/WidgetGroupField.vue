<template>
  <div class="widget-group-field">
    <el-select
      :model-value="modelValue"
      multiple
      collapse-tags
      collapse-tags-tooltip
      placeholder="请选择元件组别"
      style="width: 100%"
      @update:model-value="emit('update:modelValue', $event)"
    >
      <el-option
        v-for="group in groups"
        :key="String(group.id)"
        :label="group.name"
        :value="String(group.id)"
      />
    </el-select>
    <div
      v-if="!creating"
      class="new-row"
    >
      <el-button
        link
        type="primary"
        @click="startCreate"
      >
        新建组别
      </el-button>
      <span
        v-if="!groups.length"
        class="hint"
      >还没有组别，先建一个再导入</span>
    </div>
    <div
      v-else
      class="create-row"
    >
      <el-input
        v-model.trim="newName"
        placeholder="组别名称"
        @keyup.enter="create"
      />
      <el-button
        size="small"
        @click="creating = false"
      >
        取消
      </el-button>
      <el-button
        size="small"
        type="primary"
        :loading="saving"
        @click="create"
      >
        创建
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { errorMessage } from '@/utils/value'
import { ref } from "vue";
import { ElMessage } from "element-plus";
import { addWidgetGroupApi, type WidgetGroupItem } from "@/service/api/flexibleKanban";

const props = defineProps<{
  modelValue: string[];
  groups: WidgetGroupItem[];
}>();

const emit = defineEmits<{
  (e: "update:modelValue", value: string[]): void;
  (e: "created", group: WidgetGroupItem): void;
}>();

const creating = ref(false);
const saving = ref(false);
const newName = ref("");

const startCreate = () => {
  creating.value = true;
  newName.value = "";
};

const create = async () => {
  if (!newName.value) {
    ElMessage.warning("请输入组别名称");
    return;
  }
  saving.value = true;
  try {
    const res = await addWidgetGroupApi({
      name: newName.value,
      comment: newName.value,
    });
    const group = res.result;
    if (!group || group.id == null) throw new Error("服务未返回元件组 ID");
    if (group.id == null) {
      throw new Error("组别已创建但没有返回 id");
    }
    emit("created", group);
    emit("update:modelValue", [...props.modelValue, String(group.id)]);
    creating.value = false;
    ElMessage.success("已新建组别");
  } catch (error) {
    ElMessage.error(errorMessage(error, "新建组别失败"));
  } finally {
    saving.value = false;
  }
};
</script>

<style scoped lang="scss">
.widget-group-field {
  width: 100%;
}

.new-row,
.create-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.hint {
  font-size: 12px;
  color: #909399;
}

.create-row .el-input {
  flex: 1;
}
</style>
