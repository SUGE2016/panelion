const CALLBACK_QUERY_KEYS = ['sso_token', 'user_id', 'username']

const firstQueryValue = (value: unknown): string => {
  if (Array.isArray(value)) return value[0] == null ? '' : String(value[0])
  return value == null ? '' : String(value)
}

export const isSafeInternalRoute = (value: unknown): value is string => {
  const path = firstQueryValue(value).trim()
  return path.startsWith('/') && !path.startsWith('//') && !path.includes('://')
}

export const cleanLoginQuery = (query: Record<string, unknown>) => {
  const cleaned: Record<string, string> = {}
  Object.entries(query).forEach(([key, value]) => {
    if (CALLBACK_QUERY_KEYS.includes(key)) return
    const normalized = firstQueryValue(value)
    if (normalized) cleaned[key] = normalized
  })
  return cleaned
}

export const getPostLoginLocation = (
  query: Record<string, unknown>,
  fallbackPath: string
): string | { path: string; query: Record<string, string> } => {
  const redirect = firstQueryValue(query.redirect)
  if (isSafeInternalRoute(redirect) && !redirect.startsWith('/login')) return redirect

  const preserved: Record<string, string> = {}
  ;['embed', 'lang'].forEach(key => {
    const value = firstQueryValue(query[key])
    if (value) preserved[key] = value
  })
  return Object.keys(preserved).length ? { path: fallbackPath, query: preserved } : fallbackPath
}

export const buildLoginHash = (currentHash: string): string => {
  const fullPath = currentHash.replace(/^#/, '') || '/widgets'
  if (fullPath.startsWith('/login')) return `#${fullPath}`

  const query = new URLSearchParams()
  query.set('redirect', fullPath)
  try {
    const current = new URL(fullPath, 'https://manager.local')
    const embed = current.searchParams.get('embed')
    const lang = current.searchParams.get('lang')
    if (embed) query.set('embed', embed)
    if (lang) query.set('lang', lang)
  } catch {
    // redirect 仍会保留原始 hash，路由层会再次进行内部地址校验
  }
  return `#/login?${query.toString()}`
}

export const buildSsoReturnUrl = (href: string): string => {
  const url = new URL(href)
  const rawHash = url.hash.replace(/^#/, '') || '/login'
  const [path, rawQuery = ''] = rawHash.split('?')
  const query = new URLSearchParams(rawQuery)
  CALLBACK_QUERY_KEYS.forEach(key => query.delete(key))
  const suffix = query.toString()
  url.hash = `${path || '/login'}${suffix ? `?${suffix}` : ''}`
  return url.toString()
}
