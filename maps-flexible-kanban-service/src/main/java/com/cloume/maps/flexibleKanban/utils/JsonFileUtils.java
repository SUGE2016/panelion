package com.cloume.maps.flexibleKanban.utils;

import com.alibaba.fastjson.JSON;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * JSON文件读取工具类
 * @author AI Assistant
 * @date 2025
 */
@Component
public class JsonFileUtils {

    /**
     * 读取classpath下的JSON文件并转换为Map类型
     * @param filePath 文件路径（相对于classpath）
     * @return Map<String, Object> 类型的JSON数据
     */
    public static Map<String, Object> readJsonFileToMap(String filePath) {
        try {
            ClassPathResource resource = new ClassPathResource(filePath);
            InputStream inputStream = resource.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));

            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line);
            }

            reader.close();
            inputStream.close();

            // 使用fastjson将JSON字符串转换为Map
            return JSON.parseObject(content.toString(), Map.class);
        } catch (Exception e) {
            throw new RuntimeException("读取JSON文件失败: " + filePath, e);
        }
    }


    /**
     * 读取authorities.json文件并转换为Map
     * @return authorities数据的Map
     */
    public static Map<String, Object> readAuthoritiesJson() {
        return readJsonFileToMap("authorities.json");
    }
}
