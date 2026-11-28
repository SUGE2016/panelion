import { isRecord } from '@/utils/value'

function flattenEntity(value: unknown): unknown {
  if (!isRecord(value)) return value
  const { attributes, ...rest } = value
  return isRecord(attributes) ? { ...rest, ...attributes } : value
}

export function transformStrapiResponse<T>(response: unknown): T {
  const envelope = isRecord(response) && Object.prototype.hasOwnProperty.call(response, 'result') ? response.result : response
  if (!isRecord(envelope) || !Object.prototype.hasOwnProperty.call(envelope, 'data')) return envelope as T
  const data = envelope.data
  if (Array.isArray(data)) {
    const meta = isRecord(envelope.meta) ? envelope.meta : {}
    const pagination = isRecord(meta.pagination) ? meta.pagination : {}
    return { result: data.map(flattenEntity), count: typeof pagination.total === 'number' ? pagination.total : data.length } as T
  }
  return flattenEntity(data) as T
}
