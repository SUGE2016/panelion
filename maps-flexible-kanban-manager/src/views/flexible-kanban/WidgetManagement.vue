<template>
  <div class="widget-management-page">
    <div class="top-toolbar">
      <div class="search-left">
        <el-input
          v-model="queryForm.name"
          placeholder="请输入元件名称"
          clearable
          style="width: 260px"
          @input="handleAutoSearch"
          @clear="handleAutoSearch"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>

      <div class="actions-right">
        <el-button
          type="primary"
          @click="openCreateDialog"
        >
          新建元件
        </el-button>
        <el-button @click="openZipDialog">
          导入
        </el-button>
        <div class="view-switch-group">
          <button
            type="button"
            class="switch-btn"
            :class="{ active: viewType === 'card' }"
            title="网格视图"
            @click="changeViewType('card')"
          >
            <el-icon><Menu /></el-icon>
          </button>
          <button
            type="button"
            class="switch-btn"
            :class="{ active: viewType === 'list' }"
            title="列表视图"
            @click="changeViewType('list')"
          >
            <el-icon><List /></el-icon>
          </button>
        </div>
      </div>
    </div>

    <!-- 列表模式 -->
    <div
      v-if="viewType === 'list'"
      class="view-container list-view"
    >
      <UnifiedTable
        v-model:current-page="pageable.pageNum"
        v-model:page-size="pageable.pageSize"
        :data="tableData"
        :columns="columns"
        :loading="loading"
        :total="pageable.total"
        :height="'100%'"
        :show-search="false"
        @size-change="handleSizeChange"
        @current-change="handleCurrentChange"
      >
        <template #groupName="{ row }">
          {{ getGroupNameText(row.groupName) }}
        </template>

        <template #operation="{ row }">
          <div class="operation-group">
            <el-button
              link
              type="primary"
              size="small"
              @click="openDetailDialog(row)"
            >
              详情
            </el-button>
            <el-button
              link
              type="primary"
              size="small"
              @click="handleDownload(row)"
            >
              下载
            </el-button>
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
    </div>

    <!-- 卡片模式 -->
    <div
      v-else
      v-loading="loading"
      class="view-container card-view"
    >
      <div
        v-if="tableData.length"
        class="card-grid"
      >
        <div
          v-for="widget in tableData"
          :key="widget.id"
          class="widget-card"
        >
          <div class="card-header">
            <div class="card-img-box">
              <img
                v-if="imageSrcMap[String(widget.id)]"
                :src="imageSrcMap[String(widget.id)]"
                alt="icon"
              >
              <el-icon
                v-else
                class="empty-icon"
              >
                <Picture />
              </el-icon>
            </div>
            <div class="card-info">
              <div class="title-row">
                <span
                  class="widget-title"
                  :title="widget.name"
                >{{ widget.name }}</span>
                <div class="card-actions">
                  <el-button
                    link
                    type="primary"
                    size="small"
                    @click="openDetailDialog(widget)"
                  >
                    详情
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    size="small"
                    @click="handleDownload(widget)"
                  >
                    下载
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    size="small"
                    @click="openEditDialog(widget)"
                  >
                    编辑
                  </el-button>
                  <el-button
                    link
                    type="danger"
                    size="small"
                    @click="handleDelete(widget)"
                  >
                    移除
                  </el-button>
                </div>
              </div>
              <div class="meta-row">
                <span class="version-tag">{{ widget.version || '-' }}</span>
                <span class="file-size">{{ widget.fileSize || '-' }}</span>
              </div>
              <div class="group-row">
                <el-tag
                  size="small"
                  type="info"
                >
                  {{ getGroupNameText(widget.groupName) }}
                </el-tag>
              </div>
            </div>
          </div>
          <div
            class="card-desc"
            :title="widget.comment"
          >
            {{ widget.comment || '暂无描述' }}
          </div>
        </div>
      </div>

      <div
        v-else-if="!loading"
        class="empty-card-state"
      >
        <el-empty description="暂无元件" />
      </div>

      <div class="card-pagination">
        <el-pagination
          v-model:current-page="pageable.pageNum"
          v-model:page-size="pageable.pageSize"
          :page-sizes="[12, 24, 36, 48]"
          :total="pageable.total"
          layout="total, sizes, prev, pager, next, jumper"
          size="small"
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </div>

    <!-- 新增/编辑抽屉 -->
    <WidgetFormDrawer
      v-model="drawerVisible"
      :initial-value="editingItem"
      :wgroup-list="wgroupList"
      @success="fetchData"
      @group-created="onGroupCreated"
    />
    <WidgetZipImportDrawer
      v-model="zipDrawerVisible"
      :wgroup-list="wgroupList"
      @success="fetchData"
      @group-created="onGroupCreated"
    />
    <WidgetDetailDrawer
      v-model="detailVisible"
      :widget-id="detailId"
      :groups="wgroupList"
    />
  </div>
</template>

<script setup lang="ts">
import { errorMessage } from '@/utils/value'
import { onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { List, Menu, Picture, Search } from '@element-plus/icons-vue'
import UnifiedTable, { type TableColumn } from '@/components/common/UnifiedTable.vue'
import WidgetFormDrawer from './components/WidgetFormDrawer.vue'
import WidgetZipImportDrawer from './components/WidgetZipImportDrawer.vue'
import WidgetDetailDrawer from './components/WidgetDetailDrawer.vue'
import { debounce } from '@/utils'
import {
  deleteWidgetApi,
  downloadWidgetFileApi,
  getWidgetGroupListApi,
  getWidgetListApi,
  getWidgetImageSrcApi,
  type WidgetGroupItem,
  type WidgetItem,
} from '@/service/api/flexibleKanban'

const { t } = useI18n()
const loading = ref(false)
const viewType = ref<'list' | 'card'>('list')
const drawerVisible = ref(false)
const zipDrawerVisible = ref(false)
const detailVisible = ref(false)
const detailId = ref<string | number | null>(null)
const editingItem = ref<WidgetItem | null>(null)

const queryForm = reactive({
  name: '',
})

const pageable = reactive({
  pageNum: 1,
  pageSize: 20,
  total: 0,
})

const tableData = ref<WidgetItem[]>([])
const wgroupList = ref<WidgetGroupItem[]>([])
const wgroupMap = reactive<Record<string, string>>({})
const imageSrcMap = reactive<Record<string, string>>({})

const columns: TableColumn[] = [
  {
    prop: 'name',
    label: '元件名称',
    width: 168,
    showOverflowTooltip: true,
  },
  {
    prop: 'groupName',
    label: '所属组别',
    width: 120,
    showOverflowTooltip: true,
    slotName: 'groupName',
  },
  {
    prop: 'comment',
    label: '元件描述',
    minWidth: 180,
    showOverflowTooltip: true,
  },
  {
    prop: 'version',
    label: '版本号',
    width: 88,
  },
  {
    prop: 'fileSize',
    label: '文件大小',
    width: 88,
  },
  {
    prop: 'operation',
    label: '操作',
    width: 196,
    align: 'center',
    slotName: 'operation',
  },
]

const getGroupNameText = (groupIdStr: string) => {
  if (!groupIdStr) return '-'
  const ids = String(groupIdStr).split(',').filter(Boolean)
  return ids.map(id => wgroupMap[id] || id).join(', ')
}

const loadWidgetImages = (list: WidgetItem[]) => {
  list.forEach(widget => {
    if (widget.image && widget.id != null) {
      const key = String(widget.id)
      if (!imageSrcMap[key]) {
        getWidgetImageSrcApi(widget.image).then(src => {
          if (src) {
            imageSrcMap[key] = src
          }
        })
      }
    }
  })
}

const fetchWidgetGroups = async () => {
  try {
    const res = await getWidgetGroupListApi({ page: 1, size: 10000 })
    if (res && Array.isArray(res.result)) {
      wgroupList.value = res.result
      Object.keys(wgroupMap).forEach(key => delete wgroupMap[key])
      res.result.forEach((g: WidgetGroupItem) => {
        if (g.id) wgroupMap[String(g.id)] = g.name
      })
    }
  } catch (error) {
    console.error('获取元件组别失败', error)
  }
}

let requestVersion = 0
const fetchData = async () => {
  const version = ++requestVersion
  loading.value = true
  try {
    const res = await getWidgetListApi({
      name: queryForm.name || null,
      page: pageable.pageNum,
      size: pageable.pageSize,
    })
    if (version !== requestVersion) return
    if (res && Array.isArray(res.result)) {
      tableData.value = res.result
      pageable.total = res.count || 0
      loadWidgetImages(res.result)
    } else {
      tableData.value = []
      pageable.total = 0
    }
  } catch (error) {
    if (version !== requestVersion) return
    console.error('获取元件列表失败', error)
    ElMessage.error(errorMessage(error, '查询元件列表失败'))
    tableData.value = []
    pageable.total = 0
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

const changeViewType = (type: 'list' | 'card') => {
  viewType.value = type
  pageable.pageNum = 1
  pageable.pageSize = type === 'card' ? 12 : 20
  fetchData()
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

const openZipDialog = () => {
  zipDrawerVisible.value = true
}

const onGroupCreated = (group: WidgetGroupItem) => {
  if (!group?.id) return
  if (!wgroupList.value.some(item => String(item.id) === String(group.id))) {
    wgroupList.value = [...wgroupList.value, group]
  }
  wgroupMap[String(group.id)] = group.name
}

const openDetailDialog = (row: WidgetItem) => {
  detailId.value = row.id ?? null
  detailVisible.value = true
}

const openEditDialog = (row: WidgetItem) => {
  editingItem.value = { ...row }
  drawerVisible.value = true
}

watch(drawerVisible, visible => {
  if (!visible) {
    editingItem.value = null
  }
})

const handleDownload = async (row: WidgetItem) => {
  try {
    const res = await downloadWidgetFileApi(row.id!)
    const blob = new Blob([res.data], { type: 'application/octet-stream' })
    const fileName = row.src ? row.src.split('/').pop() || `${row.name}` : `${row.name}`
    const link = document.createElement('a')
    link.href = window.URL.createObjectURL(blob)
    link.download = fileName
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(link.href)
    ElMessage.success('已发起文件下载')
  } catch (error) {
    ElMessage.error(errorMessage(error, '下载文件失败'))
  }
}

const handleDelete = async (row: WidgetItem) => {
  try {
    await ElMessageBox.confirm(t('common.deleteNamed', { name: row.name }), t('common.deleteTitle'), {
      confirmButtonText: t('common.delete'),
      cancelButtonText: t('common.cancel'),
    })
    await deleteWidgetApi(row.id!)
    ElMessage.success('删除成功')
    if (tableData.value.length === 1 && pageable.pageNum > 1) {
      pageable.pageNum -= 1
    }
    fetchData()
  } catch {
    // cancelled
  }
}

onMounted(async () => {
  await fetchWidgetGroups()
  fetchData()
})
</script>

<style scoped lang="scss">
.widget-management-page {
  height: 100%;
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.top-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #ffffff;
  padding: 0.75rem 1.25rem;
  border-radius: 6px;
  border: 1px solid #e5e7eb;

  .search-left {
    display: flex;
    align-items: center;
    gap: 0.75rem;
  }

  .actions-right {
    display: flex;
    align-items: center;
    gap: 1rem;

    .view-switch-group {
      display: flex;
      align-items: center;
      background: #e2e8f0;
      border-radius: 4px;
      padding: 2px;

      .switch-btn {
        border: none;
        background: transparent;
        color: #64748b;
        padding: 4px 8px;
        border-radius: 4px;
        cursor: pointer;
        display: flex;
        align-items: center;
        justify-content: center;
        transition: all 0.2s;

        &.active {
          background: #ffffff;
          color: #344d73;
          box-shadow: 0 1px 2px rgba(0, 0, 0, 0.1);
        }

        &:hover:not(.active) {
          color: #1e293b;
        }
      }
    }
  }
}

.view-container {
  flex: 1;
  min-height: 0;

  &.list-view {
    height: 100%;

    :deep(.el-table__inner-wrapper) {
      overflow-x: hidden;
    }
  }

  &.card-view {
    display: flex;
    flex-direction: column;
    height: 100%;

    .card-grid {
      flex: 1;
      overflow-y: auto;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
      grid-auto-rows: max-content;
      align-content: start;
      gap: 1rem;
      padding-right: 4px;
    }

    .widget-card {
      background: #ffffff;
      border: 1px solid #e5e7eb;
      border-radius: 8px;
      padding: 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      box-shadow: 0 1px 3px rgba(0, 0, 0, 0.05);
      transition: all 0.2s;

      &:hover {
        box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
        border-color: #cbd5e1;
      }

      .card-header {
        display: flex;
        gap: 0.875rem;

        .card-img-box {
          width: 74px;
          height: 74px;
          flex-shrink: 0;
          border-radius: 6px;
          background: #344d73;
          overflow: hidden;
          display: flex;
          align-items: center;
          justify-content: center;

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

        .card-info {
          flex: 1;
          min-width: 0;
          display: flex;
          flex-direction: column;
          justify-content: space-between;

          .title-row {
            display: flex;
            align-items: center;
            justify-content: space-between;

            .widget-title {
              font-size: 1rem;
              font-weight: 700;
              color: #1e293b;
              overflow: hidden;
              text-overflow: ellipsis;
              white-space: nowrap;
            }

            .card-actions {
              display: flex;
              gap: 4px;
            }
          }

          .meta-row {
            display: flex;
            align-items: center;
            gap: 0.75rem;
            font-size: 0.75rem;
            color: #64748b;

            .version-tag {
              background: #f1f5f9;
              padding: 1px 6px;
              border-radius: 4px;
              color: #475569;
            }
          }
        }
      }

      .card-desc {
        font-size: 0.8125rem;
        color: #475569;
        line-height: 1.4;
        display: -webkit-box;
        -webkit-line-clamp: 2;
        -webkit-box-orient: vertical;
        overflow: hidden;
        background: #f8fafc;
        padding: 0.5rem 0.75rem;
        border-radius: 4px;
      }
    }

    .empty-card-state {
      flex: 1;
      display: flex;
      align-items: center;
      justify-content: center;
      background: #ffffff;
      border-radius: 6px;
    }

    .card-pagination {
      margin-top: 1rem;
      display: flex;
      justify-content: flex-end;
      background: #ffffff;
      padding: 0.75rem 1.25rem;
      border-radius: 6px;
      border: 1px solid #e5e7eb;
    }
  }
}

.operation-group {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}
</style>
