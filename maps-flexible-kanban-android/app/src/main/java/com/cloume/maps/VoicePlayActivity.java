package com.cloume.maps;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.cloume.maps.common.Constants;
import com.cloume.maps.model.KeyValue;
import com.cloume.maps.repository.UrlStorageManager;
import com.cloume.maps.service.VoicePlayService;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class VoicePlayActivity extends AppCompatActivity {

    private LinearLayout container;
    private Button btnAdd, btnConfirm, btnBack;
    private Switch switchVoice; // 1楼新增：开关

    //保存数据
    private UrlStorageManager urlStorageManager;
    private VoicePlayService voicePlayService;
    private Spinner spinnerScene;


    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_key_value_input);

        container = findViewById(R.id.container);
        btnAdd = findViewById(R.id.btn_add);
        btnConfirm = findViewById(R.id.btn_confirm);
        btnBack = findViewById(R.id.btn_back);

        switchVoice = findViewById(R.id.switch_voice); // ✅ 找到 Switch

        spinnerScene = findViewById(R.id.spinner_scene); //选择场景

        urlStorageManager = new UrlStorageManager(this);

        voicePlayService = new VoicePlayService(this);

        // 🔁 恢复上次保存的开关状态
        boolean isVoiceEnabled = urlStorageManager.getVoicePlaySwitchStatus();
        switchVoice.setChecked(isVoiceEnabled);



        // ✅ 从 SP 恢复数据
        Set<KeyValue> savedData = urlStorageManager.loadDataFromSP();
        if (!savedData.isEmpty()) {
            addRowsFromData(new HashSet<>(savedData)); // 转为 List 添加
        } else {
            // 没有历史数据时，添加默认数据或空行
            addNewRow(null, null); // 添加一个空行
        }

        //监听下拉框变化
        spinnerScene.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> adapterView, View view, int position, long id) { //有选择时候的操作
                String scene = String.valueOf(position+1);
                urlStorageManager.saveAudioPlayScene(scene);
            }

            @Override
            public void onNothingSelected(AdapterView<?> adapterView) { //没有选择时候的操作
                urlStorageManager.saveAudioPlayScene("1"); //没有选择模式 为1

            }
        });

        // 📢 监听开关状态变化
        switchVoice.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                // 可选：实时响应开关变化
                Toast.makeText(VoicePlayActivity.this,
                        isChecked ? "语音已开启" : "语音已关闭",
                        Toast.LENGTH_SHORT).show();
                urlStorageManager.saveVoicePlaySwitchStatus(isChecked);
            }
        });
        //添加输入框
        btnAdd.setOnClickListener(v -> addNewRow(null,null));

        /**
         * 确认键保存
         */
        btnConfirm.setOnClickListener(v -> {
            // ✅ 保存到 SP
            urlStorageManager.saveDataToSP(collectAllData());

            // ✅ 2. 保存开关状态
            boolean isVoiceOn = switchVoice.isChecked();
            //保存开关状态
            urlStorageManager.saveVoicePlaySwitchStatus(isVoiceOn);
           /* prefs.edit()
                    .putBoolean("is_voice_enabled", isVoiceOn)
                    .apply(); */// 异步保存

            // ✅ 3. 可以在这里触发其他逻辑，比如开启语音服务
            if (isVoiceOn) {
                // 启动语音播报服务
                // startVoiceService();

            }

            Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
        });

        //返回设置页面
        btnBack.setOnClickListener(v -> {
            Intent intent = new Intent(VoicePlayActivity.this, SettingsActivity.class);
            startActivity(intent);
            finish(); // 结束当前Activity
        });

    }

    private void addNewRow(String initialKey, String initialValue) {
        View rowView = getLayoutInflater().inflate(R.layout.item_key_value, container, false);

        EditText editKey = rowView.findViewById(R.id.edit_key);
        EditText editValue = rowView.findViewById(R.id.edit_value);
        Button btnRemove = rowView.findViewById(R.id.btn_remove);


        // ✅ 设置初始值（如果传入了）
        if (initialKey != null) {
            editKey.setText(initialKey);
        }
        if (initialValue != null) {
            editValue.setText(initialValue);
        }
        //删除按钮
        btnRemove.setOnClickListener(v -> container.removeView(rowView));

        container.addView(rowView); // 直接添加到最后
    }

    private Set<KeyValue> collectAllData() {
        Set<KeyValue> list = new HashSet<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            // 此时 child 就是 item_key_value 的根布局（LinearLayout）
            EditText editKey = child.findViewById(R.id.edit_key);
            EditText editValue = child.findViewById(R.id.edit_value);

            // ✅ 安全检查
            if (editKey == null || editValue == null) {
                continue; // 跳过异常情况
            }

            String key = editKey.getText().toString().trim();
            String value = editValue.getText().toString().trim();

            if (!key.isEmpty() || !value.isEmpty()) {
                list.add(new KeyValue(key, urlStorageManager.processUrl(value))); //将APP前端需要展示的字典保存
                voicePlayService.loadAudioFile(key,urlStorageManager.processUrl(value)); //将下载好的语音文件保存
            }
        }
        return list;
    }

    private void addRowsFromData(Set<KeyValue> dataset) {
        if (dataset != null) {
            for (KeyValue kv : dataset) {
                addNewRow(kv.key, kv.value);
            }
        }
    }







}
