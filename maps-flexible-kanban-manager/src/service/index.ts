import axios from 'axios'
import type { AxiosRequestConfig, AxiosResponse } from 'axios'
import qs from 'qs'
import { AxiosCanceler } from './axiosCancel'
import { AxiosLoading } from './axiosLoading'
import { useUserStore } from '@/store'
import { defaultOptions, defaultLoadingOptions } from './config'
import type { CustomOption, CustomLoadingOption } from './config'
import {
  getRequestId,
  handleGeneralError,
  handleGeneralSuccess,
  httpErrorStatusHandle,
} from './requestUtil'
import { isPublicAuthUrl } from './authPolicy'
import { isRecord } from '@/utils/value'

interface ManagedConfig extends AxiosRequestConfig {
  options?: CustomOption
  loadingOptions?: CustomLoadingOption
}

const axiosCanceler = new AxiosCanceler()
const axiosLoading = new AxiosLoading()
const instance = axios.create({})

instance.interceptors.request.use(config => {
  const authStore = useUserStore()
  config.baseURL = ''
  const skipAuth = ['skipAuth', 'x-skip-auth'].some(name => {
    const value = config.headers.get(name)
    return value === true || value === 'true'
  })
  const publicAuth = isPublicAuthUrl(config.url || '')
  config.headers.delete('skipAuth')
  config.headers.delete('x-skip-auth')
  if (skipAuth || publicAuth) config.headers.delete('Authorization')
  else if (authStore.token) config.headers.set('Authorization', `Bearer ${authStore.token}`)
  return config
})

function finish(config?: ManagedConfig) {
  if (!config) return
  const options = config.options || defaultOptions
  if (options.loading) axiosLoading.closeLoading()
  if (options.repeatRequestCancel) {
    axiosCanceler.completePending(config, cfg => getRequestId(cfg, options.repeatRequestUrlParams))
  }
}

instance.interceptors.response.use(
  response => {
    return response
  },
  (error: unknown) => {
    const config = axios.isAxiosError(error)
      ? (error.config as ManagedConfig | undefined)
      : undefined
    if (!axios.isCancel(error)) httpErrorStatusHandle(error, config?.options?.errorMessageShow)
    return Promise.reject(error)
  }
)

function unwrap<T>(response: AxiosResponse<unknown>, options: CustomOption): T {
  let data: unknown = response.data
  if (response.config.responseType === 'blob') {
    data = { data: response.data, headers: response.headers }
  } else if (options.successResult) {
    const { successKey, successValue, entityKey } = options.successResult
    const envelope = isRecord(data) ? data : {}
    const ok = envelope[successKey] === successValue
    if (!ok) {
      handleGeneralError(
        typeof envelope[successKey] === 'number' ? envelope[successKey] : -1,
        options.codeMessageShow,
        typeof envelope.message === 'string' ? envelope.message : ''
      )
      throw data
    }
    if (options.successMessageShow) {
      handleGeneralSuccess(
        response.config.method || 'get',
        typeof envelope.message === 'string' ? envelope.message : ''
      )
    }
    if (options.formatData) data = envelope[entityKey]
  }
  return data as T
}

function request<T>(
  config: AxiosRequestConfig,
  customOptions?: CustomOption,
  loadingOptions?: CustomLoadingOption
): Promise<T> {
  const options = { ...defaultOptions, ...customOptions }
  const managed: ManagedConfig = { ...config, options, loadingOptions }
  if (options.repeatRequestCancel)
    axiosCanceler.addPending(managed, cfg => getRequestId(cfg, options.repeatRequestUrlParams))
  if (options.loading) axiosLoading.addLoading({ ...defaultLoadingOptions, ...loadingOptions })
  return instance
    .request<unknown, AxiosResponse<unknown>>(managed)
    .then(response => unwrap<T>(response, options))
    .finally(() => finish(managed))
}

export const Get = <T = unknown>(
  config: AxiosRequestConfig,
  options?: CustomOption,
  loading?: CustomLoadingOption
): Promise<T> =>
  request<T>(
    { ...config, method: 'get', paramsSerializer: params => qs.stringify(params) },
    options,
    loading
  )
export const Post = <T = unknown>(
  config: AxiosRequestConfig,
  options?: CustomOption,
  loading?: CustomLoadingOption
): Promise<T> => request<T>({ ...config, method: 'post' }, options, loading)
export const Put = <T = unknown>(
  config: AxiosRequestConfig,
  options?: CustomOption,
  loading?: CustomLoadingOption
): Promise<T> => request<T>({ ...config, method: 'put' }, options, loading)
export const Delete = <T = unknown>(
  config: AxiosRequestConfig,
  options?: CustomOption,
  loading?: CustomLoadingOption
): Promise<T> => request<T>({ ...config, method: 'delete' }, options, loading)
