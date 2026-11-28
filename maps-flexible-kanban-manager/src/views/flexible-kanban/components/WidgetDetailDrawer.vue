<template>
  <UnifiedDrawer
    :model-value="modelValue"
    title="元件详情"
    :size="560"
    :min-width="480"
    :show-footer="false"
    :show-close="true"
    @update:model-value="emit('update:modelValue', $event)"
    @cancel="emit('update:modelValue', false)"
  >
    <div
      v-loading="loading"
      class="detail-wrap"
    >
      <div class="detail-head">
        <div class="icon-box">
          <img
            v-if="iconSrc"
            :src="iconSrc"
            alt="icon"
          >
          <el-icon
            v-else
            class="empty-icon"
          >
            <Picture />
          </el-icon>
        </div>
        <div class="head-text">
          <div class="name">
            {{ widget?.name || '-' }}
          </div>
          <div class="sub">
            {{ widget?.version || '-' }} · {{ groupText }}
          </div>
        </div>
      </div>

      <dl class="meta-list">
        <div class="row">
          <dt>描述</dt>
          <dd>{{ widget?.comment || '-' }}</dd>
        </div>
        <div class="row">
          <dt>runtime</dt>
          <dd>{{ meta.runtime || '-' }}</dd>
        </div>
        <div class="row">
          <dt>tag</dt>
          <dd>{{ meta.tag || '-' }}</dd>
        </div>
        <div class="row">
          <dt>format</dt>
          <dd>{{ meta.format || '-' }}</dd>
        </div>
        <div class="row">
          <dt>大小</dt>
          <dd>{{ widget?.fileSize || '-' }}</dd>
        </div>
      </dl>

      <section class="events">
        <h3>发出 emits</h3>
        <div
          v-if="emits.length"
          class="chips"
        >
          <el-tag
            v-for="item in emits"
            :key="'e-' + item.name"
            size="small"
          >
            {{ item.name }}<span
              v-if="item.kind"
              class="kind"
            > · {{ item.kind }}</span>
          </el-tag>
        </div>
        <p
          v-else
          class="empty"
        >
          无
        </p>
      </section>

      <section class="events">
        <h3>接收 listens</h3>
        <div
          v-if="listens.length"
          class="chips"
        >
          <el-tag
            v-for="item in listens"
            :key="'l-' + item.name"
            size="small"
            type="info"
          >
            {{ item.name }}<span
              v-if="item.kind"
              class="kind"
            > · {{ item.kind }}</span>
          </el-tag>
        </div>
        <p
          v-else
          class="empty"
        >
          无
        </p>
      </section>
    </div>
  </UnifiedDrawer>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Picture } from '@element-plus/icons-vue'
import UnifiedDrawer from '@/components/common/UnifiedDrawer.vue'
import {
  getWidgetApi,
  getWidgetImageSrcApi,
  type WidgetGroupItem,
  type WidgetItem,
} from '@/service/api/flexibleKanban'

type EventItem = { name: string; kind?: string }

const props = defineProps<{
  modelValue: boolean
  widgetId?: string | number | null
  groups: WidgetGroupItem[]
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

const loading = ref(false)
const widget = ref<WidgetItem | null>(null)
const iconSrc = ref('')

const parseJson = (raw: unknown): Record<string, unknown> => {
  if (raw && typeof raw === 'object') return raw as Record<string, unknown>
  if (typeof raw !== 'string' || !raw) return {}
  try {
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

const asEvents = (raw: unknown): EventItem[] => {
  if (!Array.isArray(raw)) return []
  return raw
    .map((item) => {
      if (typeof item === 'string') return { name: item }
      if (item && typeof item === 'object' && typeof (item as EventItem).name === 'string') {
        return item as EventItem
      }
      return null
    })
    .filter((item): item is EventItem => !!item && !!item.name)
}

const meta = computed(() => parseJson(widget.value?.metaString))
const catalog = computed(() => parseJson(widget.value?.eventsString || widget.value?.events))
const emits = computed(() => asEvents(catalog.value.emits))
const listens = computed(() => asEvents(catalog.value.listens))

const groupText = computed(() => {
  const raw = widget.value?.groupName
  if (!raw) return '-'
  const map = new Map(props.groups.map((g) => [String(g.id), g.name]))
  return String(raw)
    .split(',')
    .filter(Boolean)
    .map((id) => map.get(id) || id)
    .join(', ')
})

watch(
  () => [props.modelValue, props.widgetId] as const,
  async ([visible, id]) => {
    if (!visible || id == null) {
      widget.value = null
      iconSrc.value = ''
      return
    }
    loading.value = true
    try {
      const res = await getWidgetApi(id)
      widget.value = res?.result || null
      iconSrc.value = widget.value?.image ? await getWidgetImageSrcApi(widget.value.image) : ''
    } catch {
      widget.value = null
      iconSrc.value = ''
    } finally {
      loading.value = false
    }
  }
)
</script>

<style scoped lang="scss">
.detail-wrap {
  padding: 8px 4px 16px;
  font-size: 14px;
  color: #303133;
}

.detail-head {
  display: flex;
  gap: 16px;
  align-items: center;
  margin-bottom: 20px;
}

.icon-box {
  width: 72px;
  height: 72px;
  border: 1px dashed #dcdfe6;
  border-radius: 6px;
  background: #344d73;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  flex: none;

  img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }

  .empty-icon {
    font-size: 28px;
    color: #909399;
  }
}

.head-text {
  min-width: 0;

  .name {
    font-size: 16px;
    font-weight: 600;
    color: #183560;
  }

  .sub {
    margin-top: 6px;
    font-size: 13px;
    color: #909399;
  }
}

.meta-list {
  margin: 0 0 20px;
}

.row {
  display: grid;
  grid-template-columns: 72px 1fr;
  gap: 12px;
  padding: 8px 0;
  border-bottom: 1px solid #eef0f4;

  dt {
    margin: 0;
    color: #909399;
  }

  dd {
    margin: 0;
    word-break: break-all;
  }
}

.events {
  margin-bottom: 16px;

  h3 {
    margin: 0 0 8px;
    font-size: 14px;
    color: #183560;
  }
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.kind {
  color: #909399;
}

.empty {
  margin: 0;
  color: #c0c4cc;
}
</style>
