<template>
  <div class="widget-group-page">
    <UnifiedTable
      v-model:current-page="pageable.pageNum"
      v-model:page-size="pageable.pageSize"
      :data="tableData"
      :columns="columns"
      :loading="loading"
      :total="pageable.total"
      :height="'100%'"
      @size-change="handleSizeChange"
      @current-change="handleCurrentChange"
    >
      <template #search>
        <el-form-item label="分组名称">
          <el-input
            v-model="queryForm.name"
            placeholder="请输入分组名称"
            clearable
            style="width: 240px"
            @input="handleAutoSearch"
            @clear="handleAutoSearch"
          />
        </el-form-item>
      </template>

      <template #actions />

      <template #extra-actions>
        <el-button
          type="primary"
          @click="openCreateDialog"
        >
          新建组别
        </el-button>
      </template>

      <template #operation="{ row }">
        <div class="operation-group">
          <el-button
            link
            type="primary"
            size="small"
            @click="openEditDialog(row)"
          >
            编辑
          </el-button>
          <el-button
            link
            type="danger"
            size="small"
            @click="handleDelete(row)"
          >
            移除
          </el-button>
        </div>
      </template>
    </UnifiedTable>

    <WidgetGroupFormDrawer
      v-model="drawerVisible"
      :initial-value="editingItem"
      @success="fetchData"
    />
  </div>
</template>

<script setup lang="ts">
import { errorMessage } from '@/utils/value'
import { onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import UnifiedTable, { type TableColumn } from '@/components/common/UnifiedTable.vue'
import WidgetGroupFormDrawer from './components/WidgetGroupFormDrawer.vue'
import { debounce } from '@/utils'
import {
  deleteWidgetGroupApi,
  getWidgetGroupListApi,
  type WidgetGroupItem,
} from '@/service/api/flexibleKanban'

const { t } = useI18n()
const loading = ref(false)
const drawerVisible = ref(false)
const editingItem = ref<WidgetGroupItem | null>(null)

const queryForm = reactive({
  name: '',
})

const pageable = reactive({
  pageNum: 1,
  pageSize: 20,
  total: 0,
})

const tableData = ref<WidgetGroupItem[]>([])

const columns: TableColumn[] = [
  {
    prop: 'name',
    label: '分组名称',
    minWidth: 220,
  },
  {
    prop: 'comment',
    label: '分组描述',
    minWidth: 300,
    showOverflowTooltip: true,
  },
  {
    prop: 'operation',
    label: '操作',
    width: 140,
    align: 'center',
    slotName: 'operation',
  },
]

let requestVersion = 0
const fetchData = async () => {
  const version = ++requestVersion
  loading.value = true
  try {
    const res = await getWidgetGroupListApi({
      name: queryForm.name || null,
      page: pageable.pageNum,
      size: pageable.pageSize,
    })
    if (version !== requestVersion) return
    if (res && Array.isArray(res.result)) {
      tableData.value = res.result
      pageable.total = res.count || 0
    } else {
      tableData.value = []
      pageable.total = 0
    }
  } catch (error) {
    if (version !== requestVersion) return
    console.error('获取分组列表失败', error)
    ElMessage.error(errorMessage(error, '查询元件组别失败'))
    tableData.value = []
    pageable.total = 0
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

const handleSearch = () => {
  pageable.pageNum = 1
  fetchData()
}

const handleAutoSearch = debounce(() => {
  handleSearch()
}, 300)

const handleSizeChange = (size: number) => {
  pageable.pageSize = size
  pageable.pageNum = 1
  fetchData()
}

const handleCurrentChange = (page: number) => {
  pageable.pageNum = page
  fetchData()
}

const openCreateDialog = () => {
  editingItem.value = null
  drawerVisible.value = true
}

const openEditDialog = (row: WidgetGroupItem) => {
  editingItem.value = { ...row }
  drawerVisible.value = true
}

watch(drawerVisible, visible => {
  if (!visible) {
    editingItem.value = null
  }
})

const handleDelete = async (row: WidgetGroupItem) => {
  try {
    await ElMessageBox.confirm(t('common.deleteNamed', { name: row.name }), t('common.deleteTitle'), {
      confirmButtonText: t('common.delete'),
      cancelButtonText: t('common.cancel'),
    })
    await deleteWidgetGroupApi(row.id!)
    ElMessage.success('删除成功')
    if (tableData.value.length === 1 && pageable.pageNum > 1) {
      pageable.pageNum -= 1
    }
    fetchData()
  } catch {
    // cancelled
  }
}

onMounted(() => {
  fetchData()
})
</script>

<style scoped lang="scss">
.widget-group-page {
  height: 100%;
  display: flex;
  flex-direction: column;
}

.operation-group {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}
</style>
