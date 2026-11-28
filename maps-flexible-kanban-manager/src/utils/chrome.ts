function isOn(v: unknown) {
  return v === true || v === 1 || v === '1' || v === 'true'
}

function searchQuery(): Record<string, string> {
  const out: Record<string, string> = {}
  const raw = window.location.search.replace(/^\?/, '')
  if (!raw) return out
  raw.split('&').forEach(part => {
    const i = part.indexOf('=')
    const k = decodeURIComponent(i >= 0 ? part.slice(0, i) : part)
    const v = decodeURIComponent(i >= 0 ? part.slice(i + 1) : '1')
    if (k) out[k] = v
  })
  return out
}

/** 当前地址带 embed=1 就藏头，否则显示。不写 session。 */
export function isHeaderHidden(routeQuery?: Record<string, unknown>) {
  const q = { ...searchQuery(), ...(routeQuery || {}) }
  return isOn(q.embed)
}
