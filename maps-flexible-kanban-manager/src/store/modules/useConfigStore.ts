import { isRecord } from '@/utils/value'
import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

export type ConnectionState = 'success' | 'fail' | 'connecting'

export interface ViewConfig {
  headerLogo: string
  title: string
  version: string
  tip: string
  loginBackground?: string
  loginLogo?: string
}

export interface GlobalRegionItem {
  id: string | number
  name: string
  number?: string
  comment?: string
}

const REGION_STORAGE_KEY = 'regiondata'

const createDefaultViewConfig = (): ViewConfig => ({
  headerLogo: '',
  title: 'Panelion · 元件管理',
  version: 'v2.1.0',
  tip: '',
  loginBackground: '',
  loginLogo: '',
})

const normalizeRegion = (region: unknown): GlobalRegionItem | null => {
  if (!isRecord(region) || (typeof region.id !== 'string' && typeof region.id !== 'number'))
    return null
  return {
    id: region.id,
    name: String(region.name || region.number || region.id),
    number: region.number ? String(region.number) : '',
    comment: region.comment ? String(region.comment) : '',
  }
}

const readStoredRegion = (): GlobalRegionItem | null => {
  try {
    const raw = sessionStorage.getItem(REGION_STORAGE_KEY)
    if (!raw) return null
    return normalizeRegion(JSON.parse(raw))
  } catch {
    return null
  }
}

const syncRegionToLegacySources = (region: GlobalRegionItem | null) => {
  if (region) {
    sessionStorage.setItem(REGION_STORAGE_KEY, JSON.stringify(region))
  } else {
    sessionStorage.removeItem(REGION_STORAGE_KEY)
  }

  const config = (window.__APP_CONFIG__ ||= {})
  if (region) {
    const numericId = Number(region.id)
    config.regionData = {
      ...(config.regionData || {}),
      ...region,
      id: Number.isFinite(numericId) ? numericId : region.id,
    }
  } else {
    delete config.regionData
  }
}

export const useConfigStore = defineStore(
  'config',
  () => {
    const viewConfig = ref<ViewConfig>(createDefaultViewConfig())

    const systemConfig = ref<Record<string, unknown>>({})
    const connectionState = ref<ConnectionState>('connecting')
    const regionList = ref<GlobalRegionItem[]>([])
    const currentRegion = ref<GlobalRegionItem | null>(null)

    const MQState = computed(() => connectionState.value)
    const headerLogo = computed(() => viewConfig.value.headerLogo)
    const title = computed(() => viewConfig.value.title)
    const version = computed(() => viewConfig.value.version)
    const tip = computed(() => viewConfig.value.tip)
    const currentRegionId = computed(() =>
      currentRegion.value?.id != null ? String(currentRegion.value.id) : ''
    )

    const setViewConfig = (config: Partial<ViewConfig>) => {
      viewConfig.value = { ...viewConfig.value, ...config }
    }

    const resetViewConfig = () => {
      viewConfig.value = createDefaultViewConfig()
    }

    const setSystemConfig = (config: Record<string, unknown>) => {
      systemConfig.value = { ...config }
    }

    const setConnectionState = (state: ConnectionState) => {
      connectionState.value = state
    }

    const setMQState = (state: ConnectionState) => {
      connectionState.value = state
    }

    const setRegionList = (list: unknown) => {
      regionList.value = Array.isArray(list)
        ? (list.map(item => normalizeRegion(item)).filter(Boolean) as GlobalRegionItem[])
        : []

      if (!regionList.value.length) {
        setCurrentRegion(null)
        return
      }

      const matched = regionList.value.find(item => String(item.id) === currentRegionId.value)
      if (matched) {
        currentRegion.value = matched
        syncRegionToLegacySources(matched)
        return
      }

      setCurrentRegion(regionList.value[0])
    }

    const setCurrentRegion = (region: unknown) => {
      const normalized = normalizeRegion(region)
      currentRegion.value = normalized
      syncRegionToLegacySources(normalized)
    }

    const setCurrentRegionById = (id: string | number) => {
      const matched = regionList.value.find(item => String(item.id) === String(id))
      if (matched) {
        setCurrentRegion(matched)
      }
    }

    const bootstrapRegion = (region?: unknown) => {
      const nextRegion =
        currentRegion.value ||
        readStoredRegion() ||
        normalizeRegion(region) ||
        normalizeRegion(window.__APP_CONFIG__?.regionData)

      if (nextRegion) {
        currentRegion.value = nextRegion
        syncRegionToLegacySources(nextRegion)
      }
    }

    return {
      viewConfig,
      systemConfig,
      connectionState,
      regionList,
      currentRegion,
      MQState,
      headerLogo,
      title,
      version,
      tip,
      currentRegionId,
      setViewConfig,
      resetViewConfig,
      setSystemConfig,
      setConnectionState,
      setMQState,
      setRegionList,
      setCurrentRegion,
      setCurrentRegionById,
      bootstrapRegion,
    }
  },
  {
    persist: {
      storage: localStorage,
      paths: ['systemConfig', 'currentRegion'],
    },
  }
)

export function getConnectionState() {
  return useConfigStore().connectionState
}

export function setConnectionState(state: ConnectionState) {
  useConfigStore().setConnectionState(state)
}
