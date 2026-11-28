import type { LoadingOptions } from 'element-plus';

export const repeatErrorTipTime = 3000;

export interface CustomLoadingOption extends LoadingOptions { }

export interface CustomOption {
  repeatRequestCancel?: boolean;
  repeatRequestUrlParams?: boolean;
  loading?: boolean;
  formatData?: boolean;
  errorMessageShow?: boolean;
  codeMessageShow?: boolean;
  successMessageShow?: boolean;
  successResult?: {
    successKey: string;
    successValue: string | number;
    entityKey: string;
  };
  baseUrl?: string;
  headers?: { [key: string]: string };
}

/**
 * 默认请求配置
 */
export const defaultOptions: CustomOption = {
  repeatRequestCancel: true,
  repeatRequestUrlParams: false,
  loading: false,
  formatData: false,
  errorMessageShow: true,
  codeMessageShow: true,
  successMessageShow: false,
};

/**
 * 默认 Loading 配置
 */
export const defaultLoadingOptions: CustomLoadingOption = {
  lock: true,
  text: '加载中...',
  background: 'rgba(0, 0, 0, 0.7)',
};