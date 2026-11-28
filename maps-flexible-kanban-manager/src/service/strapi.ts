import { Get, Post, Delete, Put } from '.';
import { transformStrapiResponse } from './utils';
import type { CustomOption, CustomLoadingOption } from './config';
import type { AxiosRequestConfig } from 'axios';
const baseUrl = 'strapi/api'

export async function getCollection<T = Record<string, unknown>>(
  config: AxiosRequestConfig,
  customOption?: Partial<CustomOption>,
  loadingOptions?: CustomLoadingOption,
): Promise<{ result: T[], count: number }> {
  const params = config.params || {};
  if (!params.sort) {
    params.sort = 'updatedAt:desc';
  }
  return Get({ ...config, params, url: `${baseUrl}/${config.url}` }, customOption, loadingOptions).then(transformStrapiResponse<{ result: T[]; count: number }>);
}

export async function getOne<T>(
  config: AxiosRequestConfig & { id: string | number, url: string },
  customOption?: Partial<CustomOption>,
  loadingOptions?: CustomLoadingOption,
): Promise<T> {
  return Get<T>({ ...config, url: `${baseUrl}/${config.url}/${config.id}` }, customOption, loadingOptions);
}

export async function create<T>(
  config: AxiosRequestConfig,
  customOption?: Partial<CustomOption>,
  loadingOptions?: CustomLoadingOption,
): Promise<T> {
  return Post({ ...config, url: `${baseUrl}/${config.url}`, data: { data: config.data } }, customOption, loadingOptions).then(transformStrapiResponse<T>);
}

export async function update<T>(
  config: AxiosRequestConfig & { id: string | number, url: string },
  customOption?: Partial<CustomOption>,
  loadingOptions?: CustomLoadingOption,
): Promise<T> {
  return Put({ ...config, data: { data: config.data }, url: `${baseUrl}/${config.url}/${config.id}` }, customOption, loadingOptions).then(transformStrapiResponse<T>);
}

export async function deleteOne<T>(
  config: AxiosRequestConfig & { id: string | number, url: string },
  customOption?: Partial<CustomOption>,
  loadingOptions?: CustomLoadingOption,
): Promise<T> {
  return Delete<T>({ ...config, url: `${baseUrl}/${config.url}/${config.id}` }, customOption, loadingOptions);
}
