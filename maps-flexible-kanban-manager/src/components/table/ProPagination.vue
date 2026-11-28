<template>
  <div class="pro-pagination">
    <el-pagination
      :current-page="currentPage"
      :page-size="pageSize"
      :page-sizes="pageSizes"
      :total="total"
      background
      layout="total, sizes, prev, pager, next"
      @update:current-page="$emit('update:current-page', $event)"
      @update:page-size="$emit('update:page-size', $event)"
      @current-change="$emit('current-change', $event)"
      @size-change="$emit('size-change', $event)"
    />
  </div>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    currentPage: number
    pageSize: number
    pageSizes?: number[]
    total: number
  }>(),
  {
    pageSizes: () => [20, 50, 100, 200],
  }
)

defineEmits<{
  (e: 'update:current-page', value: number): void
  (e: 'update:page-size', value: number): void
  (e: 'current-change', value: number): void
  (e: 'size-change', value: number): void
}>()
</script>

<style scoped lang="scss">
.pro-pagination {
  display: flex;
  justify-content: flex-end;
  padding: 12px 10px 2px;
  // border: 1px solid #e6ebf2;
  border-top: none;
  border-radius: 0 0 4px 4px;
  background: #fff;
  min-width: 0;
  overflow-x: auto;
  overflow-y: hidden;
}

:deep(.el-pagination) {
  flex-wrap: nowrap;
}

:deep(.el-pagination .el-pager li.is-active) {
  background: #1f3f6f;
  color: #fff;
}
</style>
