<template>
  <UnifiedDrawer
    :model-value="modelValue"
    :title="isEdit ? '编辑分组' : '新增分组'"
    :subtitle="isEdit ? '编辑元件组别' : '新建元件组别'"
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
          label="分组名称"
          prop="name"
        >
          <el-input
            v-model.trim="form.name"
            placeholder="请输入分组名称"
            clearable
          />
        </el-form-item>
        <el-form-item
          label="分组描述"
          prop="comment"
        >
          <el-input
            v-model="form.comment"
            type="textarea"
            :rows="4"
            placeholder="请输入分组描述"
          />
        </el-form-item>
      </el-form>
    </div>
  </UnifiedDrawer>
</template>

<script setup lang="ts">
import { errorMessage } from '@/utils/value'
import { computed, reactive, ref, watch } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import { ElMessage } from 'element-plus'
import UnifiedDrawer from '@/components/common/UnifiedDrawer.vue'
import {
  addWidgetGroupApi,
  editWidgetGroupApi,
  type WidgetGroupItem,
} from '@/service/api/flexibleKanban'

const props = defineProps<{
  modelValue: boolean
  initialValue?: WidgetGroupItem | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'success'): void
}>()

const formRef = ref<FormInstance | null>(null)
const submitting = ref(false)

const isEdit = computed(() => !!props.initialValue?.id)

const form = reactive<WidgetGroupItem>({
  id: undefined,
  name: '',
  comment: '',
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入分组名称', trigger: 'blur' }],
  comment: [{ required: true, message: '请输入分组描述', trigger: 'blur' }],
}

const resetForm = () => {
  form.id = undefined
  form.name = ''
  form.comment = ''
  formRef.value?.clearValidate()
}

watch(
  [() => props.modelValue, () => props.initialValue],
  ([visible, initialVal]) => {
    if (visible) {
      if (initialVal && initialVal.id != null) {
        form.id = initialVal.id
        form.name = initialVal.name || ''
        form.comment = initialVal.comment || ''
      } else {
        resetForm()
      }
    } else {
      resetForm()
    }
  },
  { immediate: true, deep: true }
)

const onCancel = () => {
  emit('update:modelValue', false)
}

const onConfirm = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async valid => {
    if (!valid) return
    submitting.value = true
    try {
      if (isEdit.value && form.id) {
        await editWidgetGroupApi(form.id, {
          name: form.name,
          comment: form.comment,
        })
        ElMessage.success('编辑分组成功')
      } else {
        await addWidgetGroupApi({
          name: form.name,
          comment: form.comment,
        })
        ElMessage.success('新增分组成功')
      }
      emit('update:modelValue', false)
      emit('success')
    } catch (error) {
      ElMessage.error(errorMessage(error, (isEdit.value ? '编辑分组失败' : '新增分组失败')))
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
</style>
