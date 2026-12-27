package com.cloume.maps.flexibleKanban.model.view;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.BaseResource;
import lombok.Data;

import jakarta.persistence.Entity;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/6/8-16:37
 */
@Data
@lombok.EqualsAndHashCode(callSuper = false)
@Entity
public class WidgetView extends BaseResource {

    /**
     * 类型 catalog：{ emits, listens }
     */
    private JSONObject events = new JSONObject();

    private JSONArray emits = new JSONArray();

    private JSONArray listens = new JSONArray();

    /**
     * 实例接收口别名（显示/助记，可重复）。关系 data_string.listen。
     * 端点身份是 widgetId + 目录口（in），不靠这个字符串。
     */
    private String listen;

    /**
     * 实例订阅的广播名（可多个元件同订）。关系 data_string.listenEvent；空则回退 listen。
     */
    private String listenEvent;

    /**
     * name
     */
    private String name;



    /**
     * 名称
     */
    private String componentName;

    /**
     * 图标
     */
    private String image;

    /**
     * js
     */
    private String src;

    /**
     * 文字描述
     */
    private JSONObject properties = new JSONObject();

    /**
     * 文字描述
     */
    private String groupName;

    /**
     * 属性
     */
    private JSONObject styles = new JSONObject();

    /**
     * 属性
     */
    private JSONObject navcomponent = new JSONObject();

    /**
     * 属性
     */
    private JSONArray options = new JSONArray();


    /**
     * 属性
     */
    private JSONObject controls = new JSONObject();
}
