export function applyAuthHeader(config, token) {
  const publicAuth = /\/auth\/(login|sso)(\/|$|\?)/.test(config.url || "");
  if (publicAuth) delete config.headers.Authorization;
  else if (token) config.headers.Authorization = token;
  return config;
}

export function rejectRequest(error, notify) {
  notify(error);
  return Promise.reject(error);
}

export function readBlobResponse(response) {
  if (!/application\/json/i.test(response.data.type || "")) return Promise.resolve(response);
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(reader.error || new Error("文件读取失败"));
    reader.onload = () => {
      try {
        const data = JSON.parse(reader.result);
        if (data && data.code != null && data.code !== 0) {
          const error = new Error(data.message || "文件下载失败");
          error.code = data.code;
          reject(error);
        } else resolve(response);
      } catch (error) { reject(error); }
    };
    reader.readAsText(response.data);
  });
}
