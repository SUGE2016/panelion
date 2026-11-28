<template>
  <UnifiedDrawer
    :model-value="modelValue"
    :title="isEdit ? '编辑元件' : '新建元件'"
    :loading="submitting"
    size="360px"
    :min-width="360"
    confirm-text="确认"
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
          v-if="!isEdit"
          label="元件脚本"
          prop="src"
        >
          <div class="upload-file-section">
            <el-upload
              drag
              action=""
              :auto-upload="false"
              :show-file-list="false"
              accept=".js"
              class="file-uploader"
              @change="handleFileChange"
            >
              <el-icon class="el-icon--upload">
                <UploadFilled />
              </el-icon>
              <div class="el-upload__text">
                上传单个 .js，名称 / 版本 / 描述 / 图标会按产物填写
              </div>
            </el-upload>
            <div
              v-if="fileName"
              class="uploaded-file-item"
            >
              <span
                class="file-name"
                :title="fileName"
              >{{ fileName }}</span>
              <el-icon
                class="delete-icon"
                @click="delFile"
              >
                <Close />
              </el-icon>
            </div>
            <p
              v-if="form.runtime"
              class="meta-hint"
            >
              runtime：{{ form.runtime }} · tag：{{ form.tag }}
            </p>
          </div>
        </el-form-item>

        <el-form-item label="元件 ICON">
          <div class="upload-img-section">
            <div class="img-preview-box">
              <img
                v-if="previewImageSrc"
                :src="previewImageSrc"
                alt="icon"
              >
              <el-icon
                v-else
                class="empty-icon"
              >
                <Picture />
              </el-icon>
            </div>
            <p class="tip-text">
              从产物提取，不支持单独上传
            </p>
          </div>
        </el-form-item>

        <el-form-item
          label="所属组别"
          prop="groupNames"
        >
          <WidgetGroupField
            v-model="form.groupNames"
            :groups="wgroupList"
            @created="onGroupCreated"
          />
        </el-form-item>

        <el-form-item
          label="元件名称"
          prop="name"
        >
          <el-input
            v-model.trim="form.name"
            placeholder="上传脚本后自动填写"
            clearable
          />
        </el-form-item>

        <el-form-item
          label="版本号"
          prop="version"
        >
          <el-input
            v-model.trim="form.version"
            placeholder="v1.0.0"
            clearable
          />
        </el-form-item>

        <el-form-item
          label="元件描述"
          prop="comment"
        >
          <el-input
            v-model="form.comment"
            type="textarea"
            :rows="3"
            placeholder="上传脚本后自动填写"
          />
        </el-form-item>

        <el-form-item
          v-if="isEdit"
          label="元件脚本"
          prop="src"
        >
          <div class="upload-file-section">
            <el-upload
              drag
              action=""
              :auto-upload="false"
              :show-file-list="false"
              accept=".js"
              class="file-uploader"
              @change="handleFileChange"
            >
              <el-icon class="el-icon--upload">
                <UploadFilled />
              </el-icon>
              <div class="el-upload__text">
                替换为新的 .js
              </div>
            </el-upload>
            <div
              v-if="fileName"
              class="uploaded-file-item"
            >
              <span
                class="file-name"
                :title="fileName"
              >{{ fileName }}</span>
              <el-icon
                class="delete-icon"
                @click="delFile"
              >
                <Close />
              </el-icon>
            </div>
          </div>
        </el-form-item>
      </el-form>
    </div>
  </UnifiedDrawer>
</template>

<script setup lang="ts">
import { errorMessage } from '@/utils/value'
import { computed, reactive, ref, watch } from 'vue'
import type { FormInstance, FormRules, UploadFile } from 'element-plus'
import { ElMessage } from 'element-plus'
import { Close, Picture, UploadFilled } from '@element-plus/icons-vue'
import UnifiedDrawer from '@/components/common/UnifiedDrawer.vue'
import WidgetGroupField from './WidgetGroupField.vue'
import { parseWidgetMeta } from '@/utils/parseWidgetMeta'
import {
  addWidgetApi,
  editWidgetApi,
  uploadWidgetFileApi,
  storeWidgetIconApi,
  getWidgetImageSrcApi,
  type WidgetGroupItem,
  type WidgetItem,
} from '@/service/api/flexibleKanban'

const props = defineProps<{
  modelValue: boolean
  initialValue?: WidgetItem | null
  wgroupList: WidgetGroupItem[]
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'success'): void
  (e: 'group-created', group: WidgetGroupItem): void
}>()

const formRef = ref<FormInstance | null>(null)
const submitting = ref(false)
const fileUploading = ref(false)
const fileName = ref('')
const previewImageSrc = ref('')
const shouldSubmitMetadata = ref(false)

const isEdit = computed(() => !!props.initialValue?.id)

const form = reactive({
  id: undefined as string | number | undefined,
  name: '',
  groupNames: [] as string[],
  version: '',
  comment: '',
  image: '',
  src: '',
  fileSize: '',
  runtime: '',
  tag: '',
  eventsString: '{}',
  metaString: '{}',
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入元件名称', trigger: 'blur' }],
  groupNames: [{ required: true, message: '请选择所属组别', trigger: 'change' }],
  version: [{ required: true, message: '请输入版本号', trigger: 'blur' }],
  src: [{ required: true, message: '请上传元件脚本', trigger: 'change' }],
}

watch(
  () => form.image,
  async (newVal) => {
    if (newVal) {
      previewImageSrc.value = await getWidgetImageSrcApi(newVal)
    } else {
      previewImageSrc.value = ''
    }
  },
  { immediate: true }
)

const resetForm = () => {
  form.id = undefined
  form.name = ''
  form.groupNames = []
  form.version = ''
  form.comment = ''
  form.image = ''
  form.src = ''
  form.fileSize = ''
  form.runtime = ''
  form.tag = ''
  form.eventsString = '{}'
  form.metaString = '{}'
  shouldSubmitMetadata.value = false
  fileName.value = ''
  previewImageSrc.value = ''
  formRef.value?.clearValidate()
}

watch(
  [() => props.modelValue, () => props.initialValue],
  ([visible, initialVal]) => {
    if (visible) {
      if (initialVal && initialVal.id != null) {
        form.id = initialVal.id
        form.name = initialVal.name || ''
        form.groupNames = initialVal.groupName
          ? String(initialVal.groupName).split(',').filter(Boolean)
          : []
        form.version = initialVal.version || ''
        form.comment = initialVal.comment || ''
        form.image = initialVal.image || ''
        form.src = initialVal.src || ''
        form.fileSize = initialVal.fileSize || ''
        form.eventsString = initialVal.eventsString || '{}'
        form.metaString = initialVal.metaString || '{}'
        shouldSubmitMetadata.value =
          initialVal.eventsString != null || initialVal.metaString != null
        try {
          const meta = JSON.parse(form.metaString)
          form.runtime = meta?.runtime || ''
          form.tag = meta?.tag || ''
        } catch {
          form.runtime = ''
          form.tag = ''
        }
        fileName.value = form.src ? form.src.split('/').pop() || form.src : ''
      } else {
        resetForm()
      }
    } else {
      resetForm()
    }
  },
  { immediate: true, deep: true }
)

const onGroupCreated = (group: WidgetGroupItem) => {
  emit('group-created', group)
}

const handleFileChange = async (uploadFile: UploadFile) => {
  const rawFile = uploadFile.raw
  if (!rawFile) return
  if (!rawFile.name.toLowerCase().endsWith('.js')) {
    ElMessage.warning('这里只接受单个 .js，多个请用导入')
    return
  }

  let meta
  try {
    meta = parseWidgetMeta(await rawFile.text())
  } catch (error) {
    ElMessage.error(errorMessage(error, '无法读取元件信息'))
    return
  }

  const formData = new FormData()
  formData.append('file', rawFile)
  fileUploading.value = true
  try {
    const res = await uploadWidgetFileApi('script', formData)
    if (res?.result?.src) {
      form.src = res.result.src
      form.fileSize = res.result.size || ''
      fileName.value = rawFile.name
      form.name = meta.name
      form.version = meta.version || 'v1.0.0'
      form.comment = meta.description || meta.name
      form.runtime = meta.runtime
      form.tag = meta.tag
      form.image = meta.icon || ''
      form.eventsString = JSON.stringify({
        emits: Array.isArray(meta.emits) ? meta.emits : [],
        listens: Array.isArray(meta.listens) ? meta.listens : [],
      })
      form.metaString = JSON.stringify({
        format: meta.format,
        runtime: meta.runtime,
        tag: meta.tag,
      })
      shouldSubmitMetadata.value = true
      ElMessage.success('已按产物填写名称 / 版本 / 描述 / 图标')
    }
  } catch (error) {
    ElMessage.error(errorMessage(error, '上传元件文件失败'))
  } finally {
    fileUploading.value = false
  }
}

const delFile = () => {
  form.src = ''
  form.fileSize = ''
  form.runtime = ''
  form.tag = ''
  form.image = ''
  form.eventsString = '{}'
  form.metaString = '{}'
  shouldSubmitMetadata.value = true
  fileName.value = ''
}

const onCancel = () => {
  emit('update:modelValue', false)
}

const onConfirm = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async valid => {
    if (!valid) return
    submitting.value = true
    try {
      const payload: Partial<WidgetItem> = {
        name: form.name,
        groupName: form.groupNames.join(','),
        version: form.version,
        comment: form.comment,
        image: form.image.startsWith('data:') ? await storeWidgetIconApi(form.image) : form.image,
        src: form.src,
        fileSize: form.fileSize,
      }
      if (!isEdit.value || shouldSubmitMetadata.value) {
        payload.eventsString = form.eventsString || '{}'
        payload.metaString = form.metaString || '{}'
      }
      if (isEdit.value && form.id) {
        await editWidgetApi(form.id, payload)
        ElMessage.success('已保存')
      } else {
        await addWidgetApi(payload)
        ElMessage.success('已新建元件')
      }
      emit('update:modelValue', false)
      emit('success')
    } catch (error) {
      ElMessage.error(errorMessage(error, (isEdit.value ? '保存失败' : '新建失败')))
    } finally {
      submitting.value = false
    }
  })
}
</script>

<style scoped lang="scss">
.drawer-form-wrap {
  padding: 1rem 0.5rem;
}

.meta-hint {
  margin: 0;
  font-size: 12px;
  color: #909399;
}

.upload-img-section {
  display: flex;
  align-items: center;
  gap: 1rem;

  .img-preview-box {
    width: 74px;
    height: 74px;
    border: 1px dashed #dcdfe6;
    border-radius: 6px;
    background: #344d73;
    display: flex;
    align-items: center;
    justify-content: center;
    overflow: hidden;

    img {
      width: 100%;
      height: 100%;
      object-fit: cover;
    }

    .empty-icon {
      font-size: 1.8rem;
      color: #909399;
    }
  }

  .tip-text {
    margin: 0;
    font-size: 12px;
    color: #909399;
  }
}

.upload-file-section {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;

  .file-uploader {
    width: 100%;
  }

  .uploaded-file-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 0.375rem 0.75rem;
    background: #f4f6f8;
    border-radius: 4px;

    .file-name {
      font-size: 0.8125rem;
      color: #344d73;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    .delete-icon {
      cursor: pointer;
      color: #f56c6c;
      font-size: 1rem;
    }
  }
}
</style>
