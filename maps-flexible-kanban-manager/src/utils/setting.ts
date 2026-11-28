export const PROCESS_TYPE_OPTIONS = [
  { label: '生产流程', value: 0 },
  { label: '物流流程', value: 1 },
]

export const DEVICE_STATUS_OPTIONS = [
  { label: '空闲', value: 0 },
  { label: '运行', value: 1 },
  { label: '换型中', value: 2 },
  { label: '堵塞', value: 3 },
  { label: '待换型', value: 4 },
  { label: '开始换型', value: 5 },
  { label: '换型结束', value: 6 },
  { label: '停机', value: 7 },
]

export const DEVICE_STATE_OPTIONS = [
  { label: '在线', value: 0 },
  { label: '离线', value: 1 },
]

const getLabelByOptions = (
  options: Array<{ label: string; value: string | number }>,
  value: string | number | null | undefined,
  fallback = '/'
) => {
  const target = options.find(item => String(item.value) === String(value))
  return target?.label || fallback
}

export const getProcessTypeLabel = (value: string | number | null | undefined) =>
  getLabelByOptions(PROCESS_TYPE_OPTIONS, value)

export const getDeviceStatusLabel = (value: string | number | null | undefined) =>
  getLabelByOptions(DEVICE_STATUS_OPTIONS, value)

export const getDeviceStateLabel = (value: string | number | null | undefined) =>
  getLabelByOptions(DEVICE_STATE_OPTIONS, value)

export const getDeviceGenericLabel = (value: boolean | number | string | null | undefined) => {
  if (value === undefined || value === null || value === '') return '/'
  return Number(value) === 1 || value === true || String(value).toLowerCase() === 'true' ? '是' : '否'
}
