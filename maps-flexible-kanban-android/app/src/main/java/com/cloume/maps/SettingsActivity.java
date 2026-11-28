package com.cloume.maps;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.cloume.maps.repository.UrlStorageManager;

public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        // 初始化界面元素
        TextView deviceSerialNumber = findViewById(R.id.device_serial_number);
        EditText webUrl = findViewById(R.id.web_url);
        TextView machineName = findViewById(R.id.machine_name);
        Button confirmButton = findViewById(R.id.confirm_button);
        //返回按钮
        Button returnButton = findViewById(R.id.back_button);
        //修改密码
        Button updatePasswordButton = findViewById(R.id.setting_update_password_button);
        //语音播报设置按钮
        Button voicePlaySettingButton = findViewById(R.id.voice_play_button);
        Button rfidTestButton = findViewById(R.id.rfid_test_button);

        rfidTestButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent intent = new Intent(SettingsActivity.this, RFIDTestActivity.class);
                startActivity(intent);
            }
        });

        voicePlaySettingButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent intent = new Intent(SettingsActivity.this, VoicePlayActivity.class);
                startActivity(intent);
                finish(); // 结束当前Activity
            }
        });

        updatePasswordButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(SettingsActivity.this, UpdatePasswordActivity.class);
                startActivity(intent);
                finish(); // 结束当前Activity
            }
        });

        returnButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(SettingsActivity.this, MainActivity.class);
                startActivity(intent);
                finish(); // 结束当前Activity
            }
        });
        String deviceName = android.os.Build.MODEL; // 设备型号
        String manufacturer = android.os.Build.MANUFACTURER; // 制造商
        String deviceFullName = manufacturer + " " + deviceName; // 完整设备名称
        machineName.setText(deviceFullName);

        String androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        // 设置默认值或从其他地方获取值
        deviceSerialNumber.setText(androidId);
        UrlStorageManager  urlStorageManager = new UrlStorageManager(this);
        webUrl.setText(urlStorageManager.getSavedUrl());

        // 添加点击事件监听器
        confirmButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String url = webUrl.getText().toString();
                urlStorageManager.saveUrl(url);
                // 这里可以添加保存设置的逻辑
                Toast.makeText(SettingsActivity.this, "设置已保存", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
