<template>
  <div class="pro-table-wrap">
    <el-table
      v-bind="$attrs"
      :data="data"
      :height="height"
      :loading="loading"
      border
      class="pro-table"
      @selection-change="$emit('selection-change', $event)"
    >
      <slot />
      <template #empty>
        <div class="empty-text">
          {{ emptyText }}
        </div>
      </template>
    </el-table>
  </div>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    data: Record<string, unknown>[]
    loading?: boolean
    height?: string | number
    emptyText?: string
  }>(),
  {
    loading: false,
    height: 'calc(100vh - 320px)',
    emptyText: '暂无数据',
  }
)

defineEmits<{
  (e: 'selection-change', rows: Record<string, unknown>[]): void
}>()
</script>

<style scoped lang="scss">
.pro-table-wrap {
  height: 100%;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #e6ebf2;
  border-top: none;
}

.empty-text {
  padding: 20px 0;
  color: #8a97a8;
}

:deep(.pro-table) {
  flex: 1;
  width: 100%;
  --el-table-header-bg-color: #edf1f6;
  --el-table-row-hover-bg-color: #f3f7fd;
  --el-table-border-color: #e6ebf2;
}

:deep(.el-table th.el-table__cell) {
  color: #294566;
  font-size: 14px;
  font-weight: 600;
  background: #edf1f6;
}

:deep(.el-table td.el-table__cell) {
  color: #4a5565;
  font-size: 14px;
}
</style>
