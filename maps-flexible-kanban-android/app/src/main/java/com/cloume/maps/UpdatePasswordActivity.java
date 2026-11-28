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

public class UpdatePasswordActivity  extends AppCompatActivity {
    private UrlStorageManager urlStorageManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.update_password);
        //原密码
        EditText original = findViewById(R.id.original_password);
        // 新密码
        EditText newPassword = findViewById(R.id.new_password);
        // 确认密码
        EditText notarizePassword = findViewById(R.id.notarize_password);
        //确认修改密码按钮
        Button confirmButton = findViewById(R.id.update_password_confirm_button);
        //返回按钮
        Button returnButton = findViewById(R.id.update_password_back_button);
        urlStorageManager = new UrlStorageManager(this);
        confirmButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String originalStr = original.getText().toString();
                String notarizeStr = notarizePassword.getText().toString();
                String confirmStr = newPassword.getText().toString();
                if(originalStr.isEmpty() || notarizeStr.isEmpty() || confirmStr.isEmpty()){
                    Toast.makeText(UpdatePasswordActivity.this, "密码不能为空", Toast.LENGTH_SHORT).show();
                    return;
                }
                if(confirmStr.length()<6 || notarizeStr.length()<6){ //密码长度不能小于6位数
                    Toast.makeText(UpdatePasswordActivity.this, "新密码长度不能小于6位数", Toast.LENGTH_SHORT).show();
                    return;
                }
                if(!urlStorageManager.getPassword().equals(MD5Util.getMd5(originalStr))){ //验证原密码是否相同
                    Toast.makeText(UpdatePasswordActivity.this, "原密码有误", Toast.LENGTH_SHORT).show();
                    return;
                }
                if(!notarizeStr.equals(confirmStr)){ //验证原密码是否相同
                    Toast.makeText(UpdatePasswordActivity.this, "两次输入的密码不一致", Toast.LENGTH_SHORT).show();
                    return;
                }
                //保存新密码
                urlStorageManager.savePassword(MD5Util.getMd5(confirmStr));
                // 这里可以添加保存设置的逻辑
                Toast.makeText(UpdatePasswordActivity.this, "密码已更新", Toast.LENGTH_SHORT).show();
            }
        });
        //返回设置页面
        returnButton.setOnClickListener(v -> {
            Intent intent = new Intent(UpdatePasswordActivity.this, SettingsActivity.class);
            startActivity(intent);
            finish(); // 结束当前Activity
        });
    }


}
