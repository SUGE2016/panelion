import { isAxiosError } from 'axios'
import { isRecord } from '@/utils/value'
import { isPublicAuthUrl } from './authPolicy'
import type { AxiosRequestConfig } from 'axios';
import { ElMessage, } from 'element-plus';
import type { MessageOptions } from 'element-plus';
import { repeatErrorTipTime } from './config';
import { loginExpiredHandler } from '@/service/api/auth'

let lastMessage: string | null = null;
let messageInstance: ReturnType<typeof ElMessage> | null = null;

export const expiredStatus = [401];
export const expiredCodes = [-403];
const showMessage = (message: string, type: MessageOptions['type']) => {
  if (lastMessage !== message) {
    messageInstance?.close();
    messageInstance = ElMessage({
      message,
      type,
    });
    lastMessage = message;
    setTimeout(() => {
      lastMessage = null;
    }, repeatErrorTipTime);
  }
};

export const handleAuthError = () => {
  showMessage('登录失效，需要重新登录', 'error');
  loginExpiredHandler();
};

const httpStatusMessages: Record<number | string, string> = {
  400: '错误的请求',
  401: '未授权，请重新登录',
  403: '没有执行此操作的权限',
  404: '请求错误，未找到该资源',
  405: '请求方法未允许',
  408: '请求超时',
  500: '服务器端出错',
  501: '网络未实现',
  502: '网络错误',
  503: '服务不可用',
  504: '网络超时',
  505: 'http版本不支持该请求',
  'GENERAL': '网络错误'
};

export const httpErrorStatusHandle = (error: unknown, codeMessageShow?: boolean) => {
  const response = isAxiosError<unknown>(error) ? error.response : undefined;
  const errStatus = response?.status || 500;
  if (expiredStatus.includes(errStatus)) {
    const url = isAxiosError(error) ? String(error.config?.url || '') : ''
    const isPublicAuth = isPublicAuthUrl(url)
    if (!isPublicAuth) return handleAuthError();
  }
  if (!codeMessageShow) return;
  const body = response?.data
  const msgKey = isRecord(body) && typeof body.message === 'string' ? body.message : errStatus
  const message = httpStatusMessages[msgKey] || String(msgKey);
  showMessage(message, 'error');
};

const methodSuccessMessages: Record<string, string> = {
  post: '操作成功',
  put: '操作成功',
  delete: '删除成功',
};
export const handleGeneralSuccess = (method: string, message: string) => {
  if (method === 'get') return;
  if (message && message.toLowerCase() !== 'ok') {
    showMessage(message, 'success');
    return;
  }
  const successMessage = methodSuccessMessages[method];
  if (successMessage) {
    showMessage(successMessage, 'success');
  }
};

export const handleGeneralError = (code: number, codeMessageShow: boolean | undefined, message = '') => {
  if (expiredCodes.includes(code)) {
    return handleAuthError();
  }
  if (message && codeMessageShow) {
    showMessage(message, 'warning');
  }
};

export const getRequestId = (
  config: AxiosRequestConfig,
  repeatRequestUrlParams?: boolean,
): string => {
  const { method, url, params, data } = config;
  if (repeatRequestUrlParams) {
    return [method, url, JSON.stringify(params), JSON.stringify(data)].join('&');
  }
  return [method, url].join('&');
};
