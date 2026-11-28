import { ElLoading } from 'element-plus';
import type { LoadingOptions } from 'element-plus';

let loadingInstance: ReturnType<typeof ElLoading.service>;

export class AxiosLoading {
  private count: number;
  private readonly customLoadingOptions: LoadingOptions;

  constructor(customLoadingOptions?: LoadingOptions) {
    this.count = 0;
    this.customLoadingOptions = {
      ...customLoadingOptions,
    };
  }

  public addLoading(loadingOptions?: LoadingOptions) {
    if (this.count === 0) {
      loadingInstance = ElLoading.service({ ...this.customLoadingOptions, ...loadingOptions });
    }
    this.count++;
  }

  public closeLoading() {
    if (this.count > 0) {
      this.count--;
      if (this.count === 0) {
        loadingInstance.close();
      }
    }
  }
}
