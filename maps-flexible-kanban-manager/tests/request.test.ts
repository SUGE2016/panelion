import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosHeaders } from 'axios'
import type { AxiosAdapter, AxiosRequestConfig } from 'axios'

const mocks = vi.hoisted(() => ({ close: vi.fn(), generalError: vi.fn(), httpError: vi.fn() }))
vi.mock('@/store', () => ({ useUserStore: () => ({ token: 'test-token' }) }))
vi.mock('element-plus', () => ({ ElLoading: { service: () => ({ close: mocks.close }) } }))
vi.mock('../src/service/requestUtil', () => ({
  getRequestId: (config: AxiosRequestConfig) => `${config.method}:${config.url}`,
  handleGeneralError: mocks.generalError,
  handleGeneralSuccess: vi.fn(),
  httpErrorStatusHandle: mocks.httpError,
}))
import { Get, Post } from '../src/service'

const respond =
  (data: unknown): AxiosAdapter =>
  async config => ({
    data,
    status: 200,
    statusText: 'OK',
    headers: new AxiosHeaders(),
    config,
  })

describe('request boundaries', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('sends the bearer token to admin-only registration', async () => {
    const adapter: AxiosAdapter = async config => {
      expect(config.headers.get('Authorization')).toBe('Bearer test-token')
      return respond({ code: 0 })(config)
    }
    await Post({ url: '/api/auth/register', adapter })
  })

  it.each(['/api/auth/login', '/api/auth/sso?redirect=test'])(
    'removes stale authorization on %s',
    async url => {
      const adapter: AxiosAdapter = async config => {
        expect(config.headers.has('Authorization')).toBe(false)
        return respond({})(config)
      }
      await Post({ url, headers: { Authorization: 'stale' }, adapter })
    }
  )

  it.each(['skipAuth', 'x-skip-auth'])(
    'honors and removes the internal %s header',
    async header => {
      const adapter: AxiosAdapter = async config => {
        expect(config.headers.has('Authorization')).toBe(false)
        expect(config.headers.has(header)).toBe(false)
        return respond({})(config)
      }
      await Get({ url: '/external', headers: { [header]: true }, adapter })
    }
  )

  it('returns the original blob and closes loading without aborting the completed request', async () => {
    const blob = new Blob(['widget-source'])
    let signal: AxiosRequestConfig['signal']
    const adapter: AxiosAdapter = async config => {
      signal = config.signal
      return respond(blob)(config)
    }
    const result = await Get<{ data: Blob }>(
      { url: '/download', responseType: 'blob', adapter },
      { loading: true }
    )
    expect(result.data).toBe(blob)
    expect(mocks.close).toHaveBeenCalledOnce()
    expect(signal).toBeDefined()
    expect(signal?.aborted).toBe(false)
  })

  it('preserves adapter errors without a config', async () => {
    const error = new Error('adapter failed')
    await expect(
      Get(
        {
          url: '/failure',
          adapter: async () => {
            throw error
          },
        },
        { loading: true }
      )
    ).rejects.toBe(error)
    expect(mocks.httpError).toHaveBeenCalledWith(error, undefined)
    expect(mocks.close).toHaveBeenCalledOnce()
  })

  it('checks the business envelope before extracting the result', async () => {
    const envelope = { code: 403, message: 'denied', result: null }
    const options = {
      formatData: true,
      successResult: { successKey: 'code', successValue: 0, entityKey: 'result' },
    }
    await expect(
      Get({ url: '/business-failure', adapter: respond(envelope) }, options)
    ).rejects.toEqual(envelope)
    expect(mocks.generalError).toHaveBeenCalledWith(403, true, 'denied')
    await expect(
      Get({ url: '/business-success', adapter: respond({ code: 0, result: { id: 7 } }) }, options)
    ).resolves.toEqual({ id: 7 })
  })
})
