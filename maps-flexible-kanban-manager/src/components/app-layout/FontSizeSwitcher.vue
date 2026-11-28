<template>
  <el-dropdown
    trigger="click"
    @command="handleCommand"
  >
    <el-button
      class="font-size-btn"
      size="small"
    >
      <el-icon class="font-size-icon">
        <Reading />
      </el-icon>
      {{ currentLabel }}
      <el-icon class="ml-1">
        <ArrowDown />
      </el-icon>
    </el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item
          v-for="item in options"
          :key="item.value"
          :command="item.value"
          :class="{ 'is-active': item.value === current.value }"
        >
          <span :style="{ fontSize: previewFontSize(item.factor) }">
            {{ resolveLabel(item.value) }}
          </span>
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowDown, Reading } from '@element-plus/icons-vue'
import {
  FONT_SIZE_CHANGE_EVENT,
  FONT_SIZE_OPTIONS,
  getCurrentFontSize,
  setCurrentFontSize,
  type FontSizeOption,
} from '@/utils/rem'

const { t, te } = useI18n()

const options = FONT_SIZE_OPTIONS
const current = ref<FontSizeOption>(getCurrentFontSize())

const resolveLabel = (value: string) => {
  const key = `header.fontSize.options.${value}`
  if (te(key)) return t(key)
  const matched = options.find(item => item.value === value)
  return matched?.label ?? value
}

const currentLabel = computed(() => resolveLabel(current.value.value))

const previewFontSize = (factor: number) => `${14 * (1 + factor)}px`

const handleCommand = (value: string) => {
  if (value === current.value.value) return
  current.value = setCurrentFontSize(value)
}

const syncFromEvent = (event: Event) => {
  const detail = (event as CustomEvent<FontSizeOption>).detail
  if (detail) current.value = detail
}

onMounted(() => {
  window.addEventListener(FONT_SIZE_CHANGE_EVENT, syncFromEvent)
})

onBeforeUnmount(() => {
  window.removeEventListener(FONT_SIZE_CHANGE_EVENT, syncFromEvent)
})
</script>

<style scoped lang="scss">
.font-size-btn {
  border-radius: 0.875rem;
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
}

.font-size-icon {
  font-size: 0.9375rem;
}

.is-active {
  color: var(--el-color-primary);
  font-weight: 600;
}
</style>
