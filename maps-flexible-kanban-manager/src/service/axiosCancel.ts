import type { AxiosRequestConfig } from 'axios';

export class AxiosCanceler {
  private readonly pendingMap: Map<string, AbortController>;

  constructor() {
    this.pendingMap = new Map<string, AbortController>();
  }

  addPending(config: AxiosRequestConfig, getRequestId: (config: AxiosRequestConfig) => string) {
    this.removePending(config, getRequestId);
    const requestId = getRequestId(config);
    const controller = new AbortController();
    config.signal = controller.signal;
    if (!this.pendingMap.has(requestId)) {
      this.pendingMap.set(requestId, controller);
    }
  }

  removePending(
    config: AxiosRequestConfig,
    getRequestId: (config: AxiosRequestConfig) => string,
  ) {
    const requestId = getRequestId(config);
    if (this.pendingMap.has(requestId)) {
      const controller = this.pendingMap.get(requestId);
      controller?.abort();
      this.pendingMap.delete(requestId);
    }
  }

  completePending(config: AxiosRequestConfig, getRequestId: (config: AxiosRequestConfig) => string) {
    const id = getRequestId(config)
    if (this.pendingMap.get(id)?.signal === config.signal) this.pendingMap.delete(id)
  }

  removeAllPending() {
    this.pendingMap.forEach((controller) => {
      controller.abort();
    });
    this.reset();
  }

  reset() {
    this.pendingMap.clear();
  }
}
