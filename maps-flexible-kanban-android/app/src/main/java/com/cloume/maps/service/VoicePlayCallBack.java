package com.cloume.maps.service;

public interface VoicePlayCallBack {

    void playAudio();

    void stopAudio();

    void releaseMediaPlayer();

    void loadAudioFile(String key,String fileUrl);


}
