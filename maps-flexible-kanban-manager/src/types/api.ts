import type { AxiosResponse } from 'axios'

export interface ApiResponse<T> {
  code: number
  message?: string
  result: T | null
  count?: number
}
export interface UploadedFile {
  src: string
  size?: string
}
export type BlobResponse = Pick<AxiosResponse<Blob>, 'data' | 'headers'>
