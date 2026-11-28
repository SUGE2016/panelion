package com.cloume.maps.service;

import android.app.Activity;
import android.media.MediaPlayer;
import android.net.Uri;
import android.widget.Toast;

import com.cloume.maps.R;
import com.cloume.maps.event.HttpCallBack;
import com.cloume.maps.repository.UrlStorageManager;
import com.cloume.maps.utils.HttpUtil;

import retrofit2.http.Url;

public class VoicePlayService implements VoicePlayCallBack{

    private Activity activity;
    private MediaPlayer mediaPlayer;
    //保存数据
    private UrlStorageManager urlStorageManager;

    public VoicePlayService(Activity activity) {
        this.activity = activity;
        urlStorageManager = new UrlStorageManager(activity);
        // 初始化MediaPlayer并设置音频源
        String audioName = urlStorageManager.getFrontEndChooseAudio();
        Uri url = urlStorageManager.getAudioFileAddress(audioName); //获取前端需要播放的语音
        // 重新创建 MediaPlayer
        if(url!=null){
            mediaPlayer = MediaPlayer.create(activity, url);

        }else{
            mediaPlayer = MediaPlayer.create(activity, R.raw.voice_play);

        }

        mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer mp) {
                // 当音频播放完成后释放资源
                releaseMediaPlayer();
            }
        });
    }
    @Override
    public void playAudio() {
        if (mediaPlayer == null) {
            String audioName = urlStorageManager.getFrontEndChooseAudio();
            Uri url = urlStorageManager.getAudioFileAddress(audioName); //获取前端需要播放的语音
            // 重新创建 MediaPlayer
            if(url!=null){
                mediaPlayer = MediaPlayer.create(activity, url);
            }else{
                mediaPlayer = MediaPlayer.create(activity, R.raw.voice_play);
            }

            // 重新设置监听器
            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    releaseMediaPlayer();
                }
            });
        }
        //播放声音的条件；播放开发必须是打开状态
        if (urlStorageManager.getVoicePlaySwitchStatus() && !mediaPlayer.isPlaying()) {
            mediaPlayer.start();
        }
    }

    @Override
    public void stopAudio() {
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            // 如果需要从头开始播放，可以添加：mediaPlayer.seekTo(0);
        }
    }

    @Override
    public void releaseMediaPlayer() {
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }

    @Override
    public void loadAudioFile(String key,String fileUrl) {
        HttpUtil.getVoice(activity, new HttpCallBack() {
            @Override
            public void onResponse(String result) {
                // result 是音频文件的路径，例如：/storage/emulated/0/Android/data/com.xxx/cache/audio.mp3
                Toast.makeText(activity, "下载成功: " + result, Toast.LENGTH_LONG).show();
                urlStorageManager.saveAudioFileAddress(key,result);

            }

            @Override
            public void onFailure(int code, String msg) {
                Toast.makeText(activity, "下载失败: " + msg, Toast.LENGTH_SHORT).show();
            }
        },fileUrl);

    }

}
