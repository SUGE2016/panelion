<template>
  <UnifiedDrawer
    :model-value="modelValue"
    title="导入元件"
    :loading="submitting"
    size="360px"
    :min-width="360"
    confirm-text="导入"
    cancel-text="取消"
    @update:model-value="emit('update:modelValue', $event)"
    @cancel="onCancel"
    @confirm="onConfirm"
  >
    <div class="drawer-form-wrap">
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        size="default"
      >
        <el-form-item
          label="文件"
          prop="fileCount"
        >
          <el-upload
            drag
            action=""
            multiple
            :auto-upload="false"
            :show-file-list="false"
            accept=".js,.zip"
            class="file-uploader"
            @change="handleFileChange"
          >
            <el-icon class="el-icon--upload">
              <UploadFilled />
            </el-icon>
            <div class="el-upload__text">
              可多选 .js，或一个 .zip
            </div>
          </el-upload>
          <div
            v-for="item in files"
            :key="item.name"
            class="uploaded-file-item"
          >
            <span class="file-name">{{ item.name }}</span>
            <span class="file-kind">{{ item.kind }}</span>
            <el-icon
              class="delete-icon"
              @click="removeFile(item.name)"
            >
              <Close />
            </el-icon>
          </div>
        </el-form-item>

        <el-form-item
          label="导入到组别"
          prop="groupNames"
        >
          <WidgetGroupField
            v-model="form.groupNames"
            :groups="wgroupList"
            @created="onGroupCreated"
          />
        </el-form-item>
      </el-form>
    </div>
  </UnifiedDrawer>
</template>

<script setup lang="ts">
import { errorMessage } from '@/utils/value'
import { reactive, ref, watch } from "vue";
import type { FormInstance, FormRules, UploadFile } from "element-plus";
import { ElMessage } from "element-plus";
import { Close, UploadFilled } from "@element-plus/icons-vue";
import UnifiedDrawer from "@/components/common/UnifiedDrawer.vue";
import WidgetGroupField from "./WidgetGroupField.vue";
import { parseWidgetMeta } from "@/utils/parseWidgetMeta";
import {
  addWidgetApi,
  importWidgetZipApi,
  storeWidgetIconApi,
  uploadWidgetFileApi,
  type WidgetGroupItem,
} from "@/service/api/flexibleKanban";

type PendingFile = { file: File; name: string; kind: "js" | "zip" };

const props = defineProps<{
  modelValue: boolean;
  wgroupList: WidgetGroupItem[];
}>();

const emit = defineEmits<{
  (e: "update:modelValue", value: boolean): void;
  (e: "success"): void;
  (e: "group-created", group: WidgetGroupItem): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = ref(false);
const files = ref<PendingFile[]>([]);

const form = reactive({
  fileCount: 0,
  groupNames: [] as string[],
});

const rules: FormRules = {
  fileCount: [
    {
      validator: (_rule, _value, callback) => {
        if (!files.value.length) callback(new Error("请选择 .js 或 .zip"));
        else callback();
      },
      trigger: "change",
    },
  ],
  groupNames: [{ required: true, message: "请选择所属组别", trigger: "change" }],
};

const reset = () => {
  form.fileCount = 0;
  form.groupNames = [];
  files.value = [];
  formRef.value?.clearValidate();
};

watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) reset();
  }
);

const handleFileChange = (uploadFile: UploadFile) => {
  const raw = uploadFile.raw;
  if (!raw) return;
  const lower = raw.name.toLowerCase();
  const kind = lower.endsWith(".zip") ? "zip" : lower.endsWith(".js") ? "js" : "";
  if (!kind) {
    ElMessage.warning("只接受 .js 或 .zip");
    return;
  }
  if (kind === "zip" && files.value.some((item) => item.kind === "zip")) {
    ElMessage.warning("一次只导入一个 zip");
    return;
  }
  if (files.value.some((item) => item.name === raw.name)) return;
  files.value.push({ file: raw, name: raw.name, kind });
  form.fileCount = files.value.length;
};

const removeFile = (name: string) => {
  files.value = files.value.filter((item) => item.name !== name);
  form.fileCount = files.value.length;
};

const onGroupCreated = (group: WidgetGroupItem) => {
  emit("group-created", group);
};

const onCancel = () => {
  emit("update:modelValue", false);
};

const importJs = async (item: PendingFile, groupName: string) => {
  const meta = parseWidgetMeta(await item.file.text());
  const uploaded = new FormData();
  uploaded.append("file", item.file);
  const stored = await uploadWidgetFileApi("script", uploaded);
  if (!stored?.result?.src) {
    throw new Error(`${item.name} 未写入对象存储`);
  }
  await addWidgetApi({
    name: meta.name,
    groupName,
    version: meta.version || "v1.0.0",
    comment: meta.description || meta.name,
    image: await storeWidgetIconApi(meta.icon),
    src: stored.result.src,
    fileSize: stored.result.size || `${Math.max(1, Math.round(item.file.size / 1024))}KB`,
    eventsString: JSON.stringify({
      emits: Array.isArray(meta.emits) ? meta.emits : [],
      listens: Array.isArray(meta.listens) ? meta.listens : [],
    }),
    metaString: JSON.stringify({
      format: meta.format,
      runtime: meta.runtime,
      tag: meta.tag,
    }),
  });
};

const importZip = async (item: PendingFile, groupName: string) => {
  const uploaded = new FormData();
  uploaded.append("file", item.file);
  const stored = await uploadWidgetFileApi("zip", uploaded);
  if (!stored?.result?.src) {
    throw new Error("zip 未写入对象存储");
  }
  const res = await importWidgetZipApi({
    src: stored.result.src,
    groupName,
  });
  return res?.result?.count ?? 0;
};

const onConfirm = async () => {
  if (!formRef.value) return;
  await formRef.value.validate(async (valid) => {
    if (!valid || !files.value.length) return;
    submitting.value = true;
    try {
      const groupName = form.groupNames.join(",");
      let count = 0;
      const succeeded = new Set<string>();
      const failed: Array<{ name: string; reason: string }> = [];
      for (const item of files.value) {
        try {
          if (item.kind === "zip") {
            count += await importZip(item, groupName);
          } else {
            await importJs(item, groupName);
            count += 1;
          }
          succeeded.add(item.name);
        } catch (error) {
          failed.push({
            name: item.name,
            reason: errorMessage(error, "导入失败"),
          });
        }
      }

      if (succeeded.size) emit("success");
      if (!failed.length) {
        ElMessage.success(`已导入 ${count} 个元件`);
        emit("update:modelValue", false);
        return;
      }

      files.value = files.value.filter((item) => !succeeded.has(item.name));
      form.fileCount = files.value.length;
      const detail = failed.map(item => `${item.name}：${item.reason}`).join("；");
      ElMessage.warning(`已导入 ${count} 个元件，${failed.length} 个文件失败。${detail}`);
    } finally {
      submitting.value = false;
    }
  });
};
</script>

<style scoped lang="scss">
.drawer-form-wrap {
  padding: 1rem 0.5rem;
}

.file-uploader {
  width: 100%;
}

.uploaded-file-item {
  margin-top: 0.5rem;
  padding: 0.375rem 0.75rem;
  background: #f4f6f8;
  border-radius: 4px;
  display: flex;
  align-items: center;
  gap: 8px;

  .file-name {
    flex: 1;
    font-size: 13px;
    color: #344d73;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .file-kind {
    font-size: 12px;
    color: #909399;
  }

  .delete-icon {
    cursor: pointer;
    color: #f56c6c;
  }
}
</style>
