package com.cloume.maps;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.cloume.maps.repository.UrlStorageManager;
import com.cloume.maps.utils.MD5Util;

public class PasswordVerifyActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_password_verify);
        // 设置返回按钮的点击事件
        Button backButton = findViewById(R.id.back_button);

        UrlStorageManager urlStorageManager = new UrlStorageManager(this);
        backButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish(); // 结束当前Activity，返回到前一个页面
            }
        });
        //验证密码的逻辑
        Button verifyButton = findViewById(R.id.verify_button);
        verifyButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                EditText passwordInput = findViewById(R.id.password_input);
                String inputPassword = MD5Util.getMd5(passwordInput.getText().toString());
                // 验证输入的密码是否正确
                if (inputPassword.equals(urlStorageManager.getPassword())) {
                    Intent intent = new Intent(PasswordVerifyActivity.this, SettingsActivity.class);
                    startActivity(intent);
                    finish(); // 关闭当前Activity
                } else {
                    Toast.makeText(PasswordVerifyActivity.this, "Incorrect password", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }
}