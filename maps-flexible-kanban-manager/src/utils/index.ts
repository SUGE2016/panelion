/**
 * 工具函数集合
 */

/**
 * 将后端返回的图片地址解析为浏览器可直接使用的地址。
 *
 * - 绝对地址、Base64、Blob 和协议相对地址保持原样。
 * - 相对地址始终拼接当前站点 Origin，不受 /maps 等部署子路径影响。
 * - 空值返回调用方提供的兜底图片。
 */
export function formatImageUrl(url?: string | null, defaultImg = ''): string {
  if (!url || typeof url !== 'string') return defaultImg

  const trimmed = url.trim()
  if (!trimmed) return defaultImg

  if (/^(?:https?:|data:|blob:|\/\/)/i.test(trimmed)) {
    return trimmed
  }

  const origin =
    window.location.origin || `${window.location.protocol}//${window.location.host}`
  const cleanPath = trimmed.replace(/^\.\//, '')
  const pathWithSlash = cleanPath.startsWith('/') ? cleanPath : `/${cleanPath}`

  return `${origin}${pathWithSlash}`
}

/**
 * 格式化日期
 */
export function formatDate(date: Date | string | number, format = 'YYYY-MM-DD HH:mm:ss'): string {
  const d = new Date(date)
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const hours = String(d.getHours()).padStart(2, '0')
  const minutes = String(d.getMinutes()).padStart(2, '0')
  const seconds = String(d.getSeconds()).padStart(2, '0')

  return format
    .replace('YYYY', String(year))
    .replace('MM', month)
    .replace('DD', day)
    .replace('HH', hours)
    .replace('mm', minutes)
    .replace('ss', seconds)
}

/**
 * 防抖函数
 */
export function debounce<Args extends unknown[], This>(
  func: (this: This, ...args: Args) => unknown,
  wait: number
): (...args: Args) => void {
  let timeout: ReturnType<typeof setTimeout> | null = null

  return function (this: This, ...args: Args) {
    if (timeout) clearTimeout(timeout)
    timeout = setTimeout(() => {
      func.apply(this, args)
    }, wait)
  }
}

/**
 * 节流函数
 */
export function throttle<Args extends unknown[], This>(
  func: (this: This, ...args: Args) => unknown,
  wait: number
): (...args: Args) => void {
  let timeout: ReturnType<typeof setTimeout> | null = null
  let previous: number | null = null
  let invokeLatest: () => unknown

  return function (this: This, ...args: Args) {
    const now = Date.now()
    const remaining = previous === null ? 0 : wait - (now - previous)
    invokeLatest = () => func.apply(this, args)

    if (remaining <= 0 || remaining > wait) {
      if (timeout) {
        clearTimeout(timeout)
        timeout = null
      }
      previous = now
      func.apply(this, args)
    } else if (!timeout) {
      timeout = setTimeout(() => {
        previous = Date.now()
        timeout = null
        invokeLatest()
      }, remaining)
    }
  }
}
