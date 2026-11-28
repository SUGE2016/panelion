export type WidgetMeta = {
  format: string
  runtime: string
  tag: string
  name: string
  version?: string
  description?: string
  icon?: string
  emits?: Array<{ name: string; kind?: string }>
  listens?: Array<{ name: string; kind?: string }>
}

export function dataUriToFile(uri: string, name = 'icon.png'): File | null {
  const match = uri.match(/^data:(image\/[\w+.-]+);base64,(.+)$/)
  if (!match) return null
  const binary = atob(match[2])
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i)
  }
  const ext = match[1].includes('jpeg') || match[1].includes('jpg') ? 'jpg' : match[1].includes('gif') ? 'gif' : 'png'
  const fileName = name.includes('.') ? name : `${name}.${ext}`
  return new File([bytes], fileName, { type: match[1] })
}

export function parseWidgetMeta(source: string): WidgetMeta {
  const installMarker = /,\s*install\s*:/g
  const match = installMarker.exec(source)
  if (!match) {
    throw new Error('不是元件产物')
  }

  const head = `${source.slice(0, match.index).trim()}}`
  let meta: WidgetMeta
  try {
    meta = JSON.parse(head)
  } catch {
    throw new Error('元件元数据不是有效 JSON')
  }
  if (!meta || meta.format !== 'custom-element' || !meta.name || !meta.tag || !meta.runtime) {
    throw new Error('元件未声明 format / name / tag / runtime')
  }
  return meta
}
