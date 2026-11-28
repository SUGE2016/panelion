import type { ApiResponse, UploadedFile, BlobResponse } from '@/types/api'
import { isRecord } from '@/utils/value'
import { Get, Post, Put, Delete } from '../index'
import { dataUriToFile } from '@/utils/parseWidgetMeta'

// 看板 API：优先 kanbanApiUrl，否则 /flexible-kanban
export function getKanbanApiUrl(): string {
  if (window.__APP_CONFIG__?.kanbanApiUrl) {
    return window.__APP_CONFIG__.kanbanApiUrl
  }
  return window.__APP_CONFIG__?.apiUrl || '/flexible-kanban'
}

// 统一图片相对路径/前缀解析函数
export function formatImageUrl(imagePath?: string | null): string {
  if (!imagePath) return ''
  if (imagePath.startsWith('http://') || imagePath.startsWith('https://')) return imagePath

  let path = imagePath

  // 1. 移除开头的 ./
  if (path.startsWith('./')) {
    path = path.slice(2)
  }

  // 2. 剥离重复的前缀 /kanban-api 或 kanban-api
  if (path.startsWith('kanban-api/')) {
    path = path.slice(10)
  } else if (path.startsWith('/kanban-api/')) {
    path = path.slice(11)
  }

  // 3. 确保以 / 开头
  if (!path.startsWith('/')) {
    path = '/' + path
  }

  const kanbanApiUrl = getKanbanApiUrl()

  // 4. 如果 path 本身已经是 /file/image... 或 /file/path...，直接与 kanbanApiUrl 拼接
  if (path.startsWith('/file/image') || path.startsWith('/file/path')) {
    return `${kanbanApiUrl}${path}`
  }

  // 5. 其它相对静态路径，拼上 /file/path
  return `${kanbanApiUrl}/file/path${path}`
}

// 异步拉取图片接口返回的 Base64 编码并转换为 img 可用的 src
export async function getWidgetImageSrcApi(imagePath?: string | null): Promise<string> {
  if (!imagePath) return ''
  if (imagePath.startsWith('data:image/')) return imagePath
  if (imagePath.startsWith('http://') || imagePath.startsWith('https://')) return imagePath

  const url = formatImageUrl(imagePath)
  try {
    const res = await Get<unknown>({ url }, { loading: false })
    if (typeof res === 'string' && res.startsWith('data:image/')) {
      return res
    }
    if (isRecord(res) && typeof res.result === 'string' && res.result.startsWith('data:image/')) {
      return res.result
    }
    if (isRecord(res) && res.result && typeof res.result === 'string') {
      return res.result
    }
    return ''
  } catch {
    return ''
  }
}

export interface WidgetGroupItem {
  id?: string | number
  name: string
  comment?: string
  [key: string]: unknown
}

export interface WidgetItem {
  id?: string | number
  name: string
  groupName: string
  version: string
  comment: string
  image: string
  src: string
  fileSize: string
  eventsString?: string
  groupId?: string | number
  metaString?: string
  [key: string]: unknown
}

export function getWidgetApi(widgetId: string | number) {
  return Get<ApiResponse<WidgetItem>>({
    url: `${getKanbanApiUrl()}/widgets/${widgetId}`,
  })
}

// 获取元件列表
export function getWidgetListApi(params: { name?: string | null; page?: number; size?: number }) {
  return Get<ApiResponse<WidgetItem[]>>({
    url: `${getKanbanApiUrl()}/widgets/list`,
    params,
  })
}

// 新增元件
export function addWidgetApi(data: Partial<WidgetItem>) {
  return Post<ApiResponse<WidgetItem>>({
    url: `${getKanbanApiUrl()}/widgets/create`,
    data,
  })
}

// 编辑元件
export function editWidgetApi(widgetId: string | number, data: Partial<WidgetItem>) {
  return Put<ApiResponse<WidgetItem>>({
    url: `${getKanbanApiUrl()}/widgets/update`,
    params: { widgetId },
    data,
  })
}

// 删除元件
export function deleteWidgetApi(widgetId: string | number) {
  return Delete<ApiResponse<string>>({
    url: `${getKanbanApiUrl()}/widgets`,
    params: { widgetId },
  })
}

export function importWidgetZipApi(data: { src: string; groupName: string }) {
  return Post<ApiResponse<{ count: number }>>({
    url: `${getKanbanApiUrl()}/widgets/import`,
    data,
  })
}

// 上传元件文件/图片
export function uploadWidgetFileApi(fileType: 'image' | 'script' | 'zip', data: FormData) {
  return Put<ApiResponse<UploadedFile>>({
    url: `${getKanbanApiUrl()}/file`,
    params: { fileType },
    data,
    headers: {
      'Content-Type': 'multipart/form-data',
    },
  })
}

export async function storeWidgetIconApi(icon?: string | null): Promise<string> {
  if (!icon) return ''
  if (icon.startsWith('/file/')) return icon
  const file = dataUriToFile(icon)
  if (!file) return ''
  const data = new FormData()
  data.append('file', file)
  const res = await uploadWidgetFileApi('image', data)
  return res?.result?.src || ''
}

// 下载元件文件
export function downloadWidgetFileApi(widgetId: string | number) {
  return Get<BlobResponse>({
    url: `${getKanbanApiUrl()}/widgets/download/${widgetId}`,
    responseType: 'blob',
  })
}

// 获取元件组列表
export function getWidgetGroupListApi(params: { name?: string | null; page?: number; size?: number }) {
  return Get<ApiResponse<WidgetGroupItem[]>>({
    url: `${getKanbanApiUrl()}/widgetGroups`,
    params,
  })
}

// 新增元件组
export function addWidgetGroupApi(data: Partial<WidgetGroupItem>) {
  return Post<ApiResponse<WidgetGroupItem>>({
    url: `${getKanbanApiUrl()}/widgetGroups`,
    data,
  })
}

// 编辑元件组
export function editWidgetGroupApi(groupId: string | number, data: Partial<WidgetGroupItem>) {
  return Put<ApiResponse<WidgetGroupItem>>({
    url: `${getKanbanApiUrl()}/widgetGroups`,
    params: { groupId },
    data,
  })
}

// 删除元件组
export function deleteWidgetGroupApi(groupId: string | number) {
  return Delete<ApiResponse<string>>({
    url: `${getKanbanApiUrl()}/widgetGroups`,
    params: { groupId },
  })
}
