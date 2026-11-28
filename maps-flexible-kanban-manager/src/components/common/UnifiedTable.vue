<template>
  <div class="unified-table">
    <div
      v-if="showSearch"
      class="search-section"
    >
      <ProQueryBar
        :model="queryModel"
        @search="handleSearch"
        @reset="handleReset"
      >
        <slot name="search" />
        <template
          v-if="$slots.actions"
          #actions
        >
          <slot name="actions" />
        </template>
        <template #extra-actions>
          <slot name="extra-actions" />
          <el-popover
            placement="bottom-end"
            :width="220"
            trigger="click"
            popper-class="column-setting-popper"
          >
            <template #reference>
              <div class="column-setting-reference">
                <el-tooltip
                  content="列设置"
                  placement="top"
                >
                  <el-button
                    :icon="Menu"
                    circle
                    class="column-setting-btn"
                  />
                </el-tooltip>
              </div>
            </template>

            <div class="column-setting-popover">
              <div class="setting-title">
                <span>列展示</span>
                <el-button
                  link
                  type="primary"
                  size="small"
                  @click="resetColumns"
                >
                  重置
                </el-button>
              </div>

              <div class="setting-list">
                <el-checkbox-group
                  v-model="visibleColumns"
                  @change="handleColumnChange"
                >
                  <div
                    v-for="col in settingColumns"
                    :key="col.prop"
                    class="setting-item"
                  >
                    <el-checkbox
                      :value="col.prop"
                      :disabled="col.fixed !== undefined"
                    >
                      {{ col.label || col.prop }}
                    </el-checkbox>
                  </div>
                </el-checkbox-group>
              </div>
            </div>
          </el-popover>
        </template>
      </ProQueryBar>
    </div>

    <div class="table-section">
      <ProTable
        ref="tableRef"
        :data="data"
        :loading="loading"
        :height="height"
        v-bind="$attrs"
        @selection-change="handleSelectionChange"
      >
        <el-table-column
          v-if="selection"
          type="selection"
          :width="selectionColWidth"
          fixed="left"
        />
        <el-table-column
          v-if="index"
          type="index"
          label="#"
          width="60"
          fixed="left"
        />

        <template
          v-for="col in displayColumns"
          :key="col.prop"
        >
          <el-table-column v-bind="col">
            <template
              v-if="col.slot || col.slotName"
              #default="scope"
            >
              <slot
                :name="col.slot || col.slotName"
                v-bind="scope"
              />
            </template>
          </el-table-column>
        </template>
      </ProTable>
    </div>

    <div class="pagination-section">
      <ProPagination
        v-model:current-page="currentPageModel"
        v-model:page-size="pageSizeModel"
        :total="total"
        :page-sizes="pageSizes"
        @current-change="handleCurrentChange"
        @size-change="handleSizeChange"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import type { VNodeChild } from 'vue'
import type { TableColumnCtx } from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'
import { Menu } from '@element-plus/icons-vue'
import ProPagination from '../table/ProPagination.vue'
import ProQueryBar from '../table/ProQueryBar.vue'
import ProTable from '../table/ProTable.vue'
import { useScale } from '@/hooks/useScale'

export interface TableColumn {
  prop: string
  label: string
  width?: string | number
  minWidth?: string | number
  fixed?: string | boolean
  slot?: string
  slotName?: string
  show?: boolean
  type?: string
  align?: string
  headerAlign?: string
  formatter?: (row: Record<string, unknown>, column: TableColumnCtx<Record<string, unknown>>, cellValue: unknown, index: number) => VNodeChild
  sortable?: boolean | string
  resizable?: boolean
  showOverflowTooltip?: boolean
}

const props = withDefaults(
  defineProps<{
    data: Record<string, unknown>[]
    columns: TableColumn[]
    queryModel?: Record<string, unknown>
    loading?: boolean
    total?: number
    currentPage?: number
    pageSize?: number
    pageSizes?: number[]
    height?: string | number
    showSearch?: boolean
    selection?: boolean
    index?: boolean
  }>(),
  {
    data: () => [],
    columns: () => [],
    queryModel: () => ({}),
    loading: false,
    total: 0,
    currentPage: 1,
    pageSize: 50,
    pageSizes: () => [20, 50, 100, 200],
    height: '100%',
    showSearch: true,
    selection: false,
    index: false,
  }
)

const emit = defineEmits<{
  (e: 'search'): void
  (e: 'reset'): void
  (e: 'update:currentPage', value: number): void
  (e: 'update:pageSize', value: number): void
  (e: 'selection-change', value: Record<string, unknown>[]): void
  (e: 'column-change', value: string[]): void
  (e: 'size-change', value: number): void
  (e: 'current-change', value: number): void
}>()

const { scale } = useScale()
const selectionColWidth = computed(() => Math.round(36 * (scale.value || 1)))

const currentPageModel = computed({
  get: () => props.currentPage,
  set: val => emit('update:currentPage', val),
})

const pageSizeModel = computed({
  get: () => props.pageSize,
  set: val => emit('update:pageSize', val),
})

const tableRef = ref<InstanceType<typeof ProTable>>()
const visibleColumns = ref<string[]>([])
const settingColumns = computed(() => props.columns.filter(col => col.prop))

const getDefaultVisibleColumns = () =>
  props.columns
    .filter(col => col.prop && col.show !== false)
    .map(col => col.prop)

const initColumns = () => {
  visibleColumns.value = getDefaultVisibleColumns()
}

onMounted(() => {
  initColumns()
})

watch(
  () => props.columns.map(col => `${col.prop}:${col.show !== false}`).join('|'),
  () => {
    const availableProps = props.columns.filter(col => col.prop).map(col => col.prop)
    if (!visibleColumns.value.length) {
      visibleColumns.value = getDefaultVisibleColumns()
      return
    }

    const visibleSet = new Set(visibleColumns.value.filter(prop => availableProps.includes(prop)))
    props.columns.forEach(col => {
      if (!col.prop) return
      if (!visibleColumns.value.includes(col.prop) && col.show !== false) {
        visibleSet.add(col.prop)
      }
    })
    visibleColumns.value = availableProps.filter(prop => visibleSet.has(prop))
  }
)

const resetColumns = () => {
  initColumns()
  emit('column-change', visibleColumns.value)
}

const displayColumns = computed(() => {
  return props.columns.filter(col => !col.prop || visibleColumns.value.includes(col.prop))
})

const handleSearch = () => emit('search')
const handleReset = () => emit('reset')
const handleCurrentChange = (val: number) => {
  emit('update:currentPage', val)
  emit('current-change', val)
}
const handleSizeChange = (val: number) => {
  emit('update:pageSize', val)
  emit('size-change', val)
}
const handleSelectionChange = (val: Record<string, unknown>[]) => emit('selection-change', val)
const handleColumnChange = (val: string[]) => emit('column-change', val)

defineExpose({
  tableRef,
})
</script>

<style scoped lang="scss">
.unified-table {
  height: 100%;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 8px;
  overflow: hidden;
  box-shadow: 0 2px 10px rgba(15, 23, 42, 0.06);
}

.search-section {
  flex-shrink: 0;
}

.table-section {
  flex: 1;
  min-height: 0;
  padding: 0 15px;
  display: flex;
  flex-direction: column;
}

.pagination-section {
  flex-shrink: 0;
  padding-bottom: 12px;
}

.column-setting-reference {
  display: inline-block;
  margin-left: 12px;
}



.column-setting-btn {
  color: #606266;
  border-color: #dcdfe6;

  &:hover {
    color: #409eff;
    border-color: #c6e2ff;
    background-color: #ecf5ff;
  }
}

.column-setting-popover {
  width: 100%;
  max-height: min(456px, calc(100vh - 164px));
  display: flex;
  flex-direction: column;
}

.setting-title {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 14px;
  font-weight: 500;
  margin-bottom: 10px;
  color: #303133;
  padding-bottom: 8px;
  border-bottom: 1px solid #ebeef5;
  position: sticky;
  top: 0;
  z-index: 1;
  background: #fff;
}

.setting-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding-right: 4px;
  scrollbar-gutter: stable;
  overscroll-behavior: contain;
}

.setting-item {
  padding: 2px 0;

  &:last-child {
    margin-bottom: 0;
  }
}
</style>

<style lang="scss">
/* 全局样式覆盖，穿透 Teleport 渲染到 body 层的列设置弹出框 */
.el-popover.column-setting-popper {
  width: 220px !important;
  max-height: min(480px, calc(100vh - 140px)) !important;
  overflow: hidden;
  box-sizing: border-box;
  padding: 12px 12px 8px !important;

  .el-checkbox {
    width: 100%;
    margin-right: 0;
    height: 22px; // 缩减每个复选框的高度，使间距更紧凑
  }

  .el-checkbox__label {
    display: inline-block;
    max-width: 150px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    vertical-align: middle;
  }
}
</style>
