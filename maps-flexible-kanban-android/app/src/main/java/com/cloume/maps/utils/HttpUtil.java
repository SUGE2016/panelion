package com.cloume.maps.utils;

import android.content.Context;
import android.util.Log;


import com.cloume.maps.common.Constants;
import com.cloume.maps.event.HttpCallBack;
import com.cloume.maps.model.RestResponse;
import com.cloume.maps.service.VoicePlayService;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.FileCallback;
import com.lzy.okgo.model.Response;
import com.zhouyou.http.EasyHttp;
import com.zhouyou.http.callback.CallBackProxy;
import com.zhouyou.http.callback.SimpleCallBack;
import com.zhouyou.http.exception.ApiException;
import com.zhouyou.http.model.ApiResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.HashMap;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

public class HttpUtil {

    private static final String TAG = "HttpUtil";

    /**
     * 下载音频文件
     * @param context
     * @param callBack
     */
    public static void getVoice(Context context, final HttpCallBack callBack,String fileUrl) {
        // 下载目标路径
        File cacheDir = context.getExternalCacheDir();
        OkGo.<File>get(fileUrl)
                .execute(new FileCallback(cacheDir.getAbsolutePath(), getFileNameFromUrl(fileUrl)) { // 直接传完整路径
                    @Override
                    public void onSuccess(Response<File> response) {
                        Headers headers = response.headers();
                        String mimeType = headers.get("Content-Type");
                        String extension = getExtensionFromMimeType(mimeType);
                        File file = response.body();
                        if (file != null && callBack != null) {
                            callBack.onResponse(file.getAbsolutePath()); // 返回文件路径
                        }
                    }
                    @Override
                    public void onError(Response<File> response) {
                        Throwable e = response.getException(); // 注意：可能是 Throwable
                        int code = -1;
                        String message = "未知错误";

                        if (e == null) {
                            message = "请求失败，异常为空";
                        } else if (e instanceof com.zhouyou.http.exception.ApiException) {
                            com.zhouyou.http.exception.ApiException apiException = (com.zhouyou.http.exception.ApiException) e;
                            code = apiException.getCode();
                            message = apiException.getMessage();
                        } else if (e instanceof IOException) {
                            message = "网络连接失败: " + e.getMessage();
                        } else if (e instanceof IllegalArgumentException) {
                            message = "参数错误: " + e.getMessage();
                        } else if (e instanceof SocketTimeoutException) {
                            message = "连接超时，请检查网络";
                        } else if (e instanceof UnknownHostException) {
                            message = "无法连接服务器，请检查网络";
                        } else {
                            message = "错误: " + e.getClass().getSimpleName() + " - " + e.getMessage();
                        }

                        Log.e("HttpUtil", "Download Error", e); // 记录日志

                        if (callBack != null) {
                            callBack.onFailure(code, message);
                        }
                    }

                });
    }

    public static String getExtensionFromMimeType(String mimeType) {
        if (mimeType == null || mimeType.isEmpty()) {
            return "";
        }
        switch (mimeType.toLowerCase()) {
            case "audio/mpeg":
                return ".mp3";
            case "audio/mp4":
            case "audio/aac":
                return ".m4a";
            case "application/pdf":
                return ".pdf";
            // 添加更多MIME类型对应的扩展名
            default:
                return "";
        }
    }
    public static String getFileNameFromUrl(String url) {
        // 获取URL中最后一个斜杠后的字符串作为文件名
        return url.substring(url.lastIndexOf('/') + 1);
    }

    /**
     * 设备注册
     *
     * @param callBack
     */
    public static void registerDevice(final HttpCallBack callBack) {

        HashMap<String, String> paramMap = new HashMap<>();
        paramMap.put("model", "");
        paramMap.put("type", "");
        paramMap.put("ip", DeviceUtil.getIP());
        paramMap.put("port", "");
        paramMap.put("serialNumber", "");
        paramMap.put("macAddress", DeviceUtil.getMacAddress());

        paramMap.put("softwareVersion", "");
        paramMap.put( "timeStamp", String.valueOf(System.currentTimeMillis()));
        paramMap.put("sign", SignUtil.createSign(paramMap, Constants.SECRET));

        FormBody.Builder builder = new FormBody.Builder();
        for (String key : paramMap.keySet()) {
            //追加表单信息
            builder.add(key, paramMap.get(key));
        }

        OkHttpClient okHttpClient = new OkHttpClient();

        RequestBody formBody = builder.build();
        Request request = new Request.Builder()
                .url(Constants.HTTP_SETTING.URL + ":1880/device/v2/register")
                .post(formBody)
                .build();

        okHttpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                //请求失败的处理
                Log.i(TAG, "设备注册失败！！");
            }

            @Override
            public void onResponse(Call call, okhttp3.Response response) {
                if (response.isSuccessful()) {
                    JSONObject responseobj;
                    try {
                        responseobj = new JSONObject(response.body().string());
                        callBack.onResponse(String.valueOf(responseobj));
                        //请求成功的处理
                        Log.i(TAG, "设备注册成功！！");
                    } catch (JSONException e) {
                        e.printStackTrace();
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                } else if (!response.isSuccessful())
                    response.close();
            }
        });
    }



}
