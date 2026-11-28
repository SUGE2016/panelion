package com.cloume.maps.repository;

import static android.content.Context.MODE_PRIVATE;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;
import android.webkit.URLUtil;

import com.cloume.maps.common.Constants;
import com.cloume.maps.model.KeyValue;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.lang.reflect.Type;
import java.util.HashSet;
import java.util.Set;

public class UrlStorageManager {
    private static final String PREF_NAME = "WebViewUrlPrefs";
    private static final String KEY_URL = "saved_url";

    private static final String PASSWORD = "password";

    private final SharedPreferences sharedPreferences;

    public UrlStorageManager(Context context) {
        // 使用Application Context避免内存泄漏
        Context appContext = context.getApplicationContext();
        sharedPreferences = appContext.getSharedPreferences(PREF_NAME, MODE_PRIVATE);
    }

    /**
     * 保存URL到SharedPreferences（自动覆盖）
     * @param url 要保存的URL
     */
    public void saveUrl(String url) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString(KEY_URL, processUrl(url));
        editor.apply();
    }

    public void savePassword(String password) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString(PASSWORD, password);
        editor.apply();
    }

    public String getPassword() {
        return sharedPreferences.getString(PASSWORD, null);
    }

    /**
     * 获取最近保存的URL
     * @return 最近保存的URL，如果没有则返回null
     */
    public String getSavedUrl() {
        return sharedPreferences.getString(KEY_URL, null);
    }

    /**
     * 验证并处理URL格式
     * @param input 用户输入的URL
     * @return 处理后的有效URL，无效时返回null
     */
    public String validateUrl(String input) {
        String processed = processUrl(input);
        return URLUtil.isValidUrl(processed) ? processed : null;
    }

    /**
     * 自动补全协议头
     */
    public String processUrl(String input) {
        if (input == null) return "";

        input = input.trim();
        if (!input.startsWith("http://") && !input.startsWith("https://")) {
            return "http://" + input;
        }
        return input;
    }

    //保存语音播报开关状态
    public void saveVoicePlaySwitchStatus(Boolean status) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putBoolean(Constants.VoicePlayConfig.VOICE_SWITCH,status);
        editor.apply();
    }
    //获取语音播报开关状态
    public Boolean getVoicePlaySwitchStatus() {
        return sharedPreferences.getBoolean(Constants.VoicePlayConfig.VOICE_SWITCH, false);
    }


    /**
     * 保存语音字典
     * @param dataList
     */
    public void saveDataToSP(Set<KeyValue> dataList) {
        SharedPreferences.Editor editor = sharedPreferences.edit();

        // 使用 Gson 将 Set<KeyValue> 转为 JSON 字符串
        Gson gson = new Gson();
        String json = gson.toJson(dataList); // 直接支持 Set

        editor.putString(Constants.VoicePlayConfig.VOICE_DICTIONARIES, json);
        editor.apply();
    }

    /**
     * 提取语音字典
     * @return
     */
    public Set<KeyValue> loadDataFromSP() {
        String json = sharedPreferences.getString(Constants.VoicePlayConfig.VOICE_DICTIONARIES, null);

        if (json == null || json.isEmpty()) {
            return new HashSet<>(); // 空集合
        }

        // Gson 反序列化：需要使用 TypeToken 指定泛型类型
        Gson gson = new Gson();
        Type setType = new TypeToken<HashSet<KeyValue>>(){}.getType();
        try {
            return gson.fromJson(json, setType);
        } catch (Exception e) {
            e.printStackTrace();
            return new HashSet<>(); // 出错返回空
        }
    }

    //保存语音文件地址
    public void saveAudioFileAddress(String fileNameAddressKey,String fileNameAddressValue) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString(fileNameAddressKey,fileNameAddressValue);
        editor.apply();
    }
    //获取语音文件地址
    public Uri getAudioFileAddress(String fileNameAddressKey) {

        String filePath = sharedPreferences.getString(fileNameAddressKey, "");
        if (filePath == null || filePath.isEmpty()) {
            Log.e("MediaPlayer", "文件路径为空");
            return null;
        }
        File file = new File(filePath);
        if (!file.exists()) {
            Log.e("MediaPlayer", "文件不存在: " + filePath);
            return null;
        }
        Uri uri = Uri.fromFile(file);

        return uri;
    }

    //保存前端传过来需要播放的语音名字
    public void saveFrontEndChooseAudio(String audioName){
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString(Constants.VoicePlayConfig.FRONT_END_CHOOSE_AUDIO,audioName);
        editor.apply();
    }
    //获取前端需要播放的语音名字
    public String getFrontEndChooseAudio() {
        return sharedPreferences.getString(Constants.VoicePlayConfig.FRONT_END_CHOOSE_AUDIO, null);
    }

    //保存语音播报场景
    public void saveAudioPlayScene(String scene){
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString(Constants.MESSAGE.AUDIO_PLAY_SCENE,scene);
        editor.apply();
    }

    //获取语音播报场景
    public String getAudioPlayScene(){
        return sharedPreferences.getString(Constants.MESSAGE.AUDIO_PLAY_SCENE, null);
    }

}
