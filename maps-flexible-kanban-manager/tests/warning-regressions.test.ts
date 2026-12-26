import { createLoginSso } from '../src/utils/createLoginSso'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { useTable } from '../src/hooks/useTable'
import { transformStrapiResponse } from '../src/service/utils'
import { useConfigStore } from '../src/store/modules/useConfigStore'
import { debounce, throttle } from '../src/utils'
import { errorMessage } from '../src/utils/value'
import { AxiosCanceler } from '../src/service/axiosCancel'
import { getRequestId } from '../src/service/requestUtil'
import type { AxiosRequestConfig } from 'axios'

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: Error) => void
  const promise = new Promise<T>((yes, no) => {
    resolve = yes
    reject = no
  })
  return { promise, resolve, reject }
}

afterEach(() => {
  vi.restoreAllMocks()
  vi.useRealTimers()
  sessionStorage.clear()
  window.__APP_CONFIG__ = {}
})

describe('table query state', () => {
  it('does not retain removed filters and preserves a zero total', async () => {
    const fetchApi = vi.fn().mockResolvedValue({ result: [], count: 0, total: 12 })
    const table = useTable({ fetchApi, immediate: false, initParam: { site: 'demo' } })
    table.searchParam.value.name = 'old'
    await table.search()
    delete table.searchParam.value.name
    await table.refresh()
    expect(fetchApi.mock.lastCall?.[0]).not.toHaveProperty('name')
    expect(table.pageable.value.total).toBe(0)
    table.searchParam.value.name = 'again'
    await table.reset()
    expect(fetchApi.mock.lastCall?.[0]).toEqual({ site: 'demo', pageNo: 1, pageSize: 50 })
  })

  it('ignores late success from an older request', async () => {
    const first = deferred<{ result: string[]; count: number }>()
    const second = deferred<{ result: string[]; count: number }>()
    const fetchApi = vi.fn().mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise)
    const table = useTable<string>({ fetchApi, immediate: false })
    const old = table.refresh()
    const current = table.refresh()
    second.resolve({ result: ['new'], count: 1 })
    await current
    first.resolve({ result: ['old'], count: 9 })
    await old
    expect(table.tableData.value).toEqual(['new'])
    expect(table.pageable.value.total).toBe(1)
    expect(table.loading.value).toBe(false)
  })

  it('does not clear new data or loading state on an older failure', async () => {
    const first = deferred<{ result: string[] }>()
    const second = deferred<{ result: string[] }>()
    const table = useTable<string>({
      immediate: false,
      fetchApi: vi.fn().mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise),
    })
    const old = table.refresh()
    const current = table.refresh()
    first.reject(new Error('old request'))
    await old
    expect(table.loading.value).toBe(true)
    second.resolve({ result: ['new'] })
    await current
    expect(table.tableData.value).toEqual(['new'])
  })

  it('clears data and ends loading on a current failure', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined)
    const table = useTable<string>({
      immediate: false,
      fetchApi: vi.fn().mockRejectedValue(new Error('offline')),
    })
    table.tableData.value = ['stale']
    await table.refresh()
    expect(table.tableData.value).toEqual([])
    expect(table.loading.value).toBe(false)
  })
})

describe('Strapi response normalization', () => {
  it('flattens a single nested entity', () => {
    expect(transformStrapiResponse({ data: { id: 3, attributes: { title: 'Demo' } } })).toEqual({
      id: 3,
      title: 'Demo',
    })
  })
  it('keeps an already flat object intact', () => {
    expect(transformStrapiResponse({ id: 3, title: 'Demo' })).toEqual({ id: 3, title: 'Demo' })
  })
  it('handles empty data, missing pagination and wrapper envelopes', () => {
    expect(transformStrapiResponse({ data: null })).toBeNull()
    expect(transformStrapiResponse(null)).toBeNull()
    expect(
      transformStrapiResponse({ result: { data: [{ id: 3, attributes: { name: 'x' } }] } })
    ).toEqual({ result: [{ id: 3, name: 'x' }], count: 1 })
    expect(transformStrapiResponse({ data: [], meta: { pagination: { total: 0 } } })).toEqual({
      result: [],
      count: 0,
    })
  })
})

describe('region selection', () => {
  it('rejects an invalid persisted region id', () => {
    setActivePinia(createPinia())
    sessionStorage.setItem('regiondata', JSON.stringify({ id: {}, name: 'bad' }))
    const store = useConfigStore()
    store.bootstrapRegion()
    expect(store.currentRegion).toBeNull()
  })
  it('selects an available region after list replacement and clears an empty list', () => {
    setActivePinia(createPinia())
    const store = useConfigStore()
    store.setRegionList([{ id: 1, name: 'First' }])
    store.setRegionList([{ id: 2, name: 'Second' }])
    expect(store.currentRegion?.id).toBe(2)
    expect(JSON.parse(sessionStorage.getItem('regiondata') || '{}').id).toBe(2)
    store.setRegionList([])
    expect(store.currentRegion).toBeNull()
    expect(window.__APP_CONFIG__?.regionData).toBeUndefined()
  })
})

describe('scheduled callbacks', () => {
  it('debounces the latest arguments with their original receiver', () => {
    vi.useFakeTimers()
    const result: string[] = []
    const callback = debounce(function (this: { id: string }, value: string) {
      result.push(this.id + value)
    }, 100)
    callback.call({ id: 'old' }, '1')
    callback.call({ id: 'new' }, '2')
    vi.advanceTimersByTime(100)
    expect(result).toEqual(['new2'])
  })
  it('throttles trailing calls using the latest arguments and receiver', () => {
    vi.useFakeTimers()
    vi.setSystemTime(0)
    const result: string[] = []
    const callback = throttle(function (this: { id: string }, value: string) {
      result.push(this.id + value)
    }, 100)
    callback.call({ id: 'first' }, '1')
    vi.advanceTimersByTime(10)
    callback.call({ id: 'second' }, '2')
    vi.advanceTimersByTime(10)
    callback.call({ id: 'last' }, '3')
    vi.advanceTimersByTime(80)
    expect(result).toEqual(['first1', 'last3'])
  })
})

describe('request cancellation ownership', () => {
  it('does not remove a newer request when the cancelled one finishes', () => {
    const canceler = new AxiosCanceler()
    const first: AxiosRequestConfig = { method: 'get', url: '/widgets' }
    const second: AxiosRequestConfig = { ...first }
    canceler.addPending(first, getRequestId)
    canceler.addPending(second, getRequestId)
    expect(first.signal?.aborted).toBe(true)
    canceler.completePending(first, getRequestId)
    canceler.addPending({ method: 'get', url: '/widgets' }, getRequestId)
    expect(second.signal?.aborted).toBe(true)
  })
  it('completes a successful request without aborting its signal', () => {
    const canceler = new AxiosCanceler()
    const request: AxiosRequestConfig = { method: 'get', url: '/widgets' }
    canceler.addPending(request, getRequestId)
    canceler.completePending(request, getRequestId)
    canceler.removeAllPending()
    expect(request.signal?.aborted).toBe(false)
  })
})

it('only presents string error messages from untrusted failures', () => {
  expect(errorMessage(new Error('offline'), 'fallback')).toBe('offline')
  expect(errorMessage({ message: { nested: true } }, 'fallback')).toBe('fallback')
  expect(errorMessage(null, 'fallback')).toBe('fallback')
})

describe('SSO probe input', () => {
  it.each([
    null,
    [],
    { result: null },
    { enabled: 'false', disableLocalLogin: 'false', authorizePath: 42 },
  ])('ignores malformed fields in %j', async input => {
    const sso = createLoginSso({ probe: async () => input })
    const state = await sso.start()
    expect(state.enabled).toBe(false)
    expect(state.disableLocalLogin).toBe(false)
    expect(state.authorizePath).toBe('')
    expect(sso.showLocalForm()).toBe(true)
  })

  it.each([false, true])(
    'accepts a valid mode with envelope=%s and stops the countdown',
    async wrapped => {
      vi.useFakeTimers()
      const mode = {
        enabled: true,
        providerName: ' HQIT ',
        disableLocalLogin: false,
        authorizePath: '/authorize',
      }
      const sso = createLoginSso({ probe: async () => (wrapped ? { result: mode } : mode) })
      await sso.start()
      expect(sso.state.autoJumping).toBe(true)
      expect(sso.state.authorizePath).toBe('/authorize')
      expect(sso.showLocalForm()).toBe(false)
      sso.chooseLocal()
      expect(vi.getTimerCount()).toBe(0)
      expect(sso.showLocalForm()).toBe(true)
      expect(sso.state.providerName).toBe('HQIT')
    }
  )
})
