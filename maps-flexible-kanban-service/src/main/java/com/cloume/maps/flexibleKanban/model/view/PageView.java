package com.cloume.maps.flexibleKanban.model.view;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.BaseResource;
import lombok.Data;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/6/9-17:01
 */
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class PageView extends BaseResource {

    /**
     * 名称
     */
    private String name;

    /**
     * 编码
     */
    private String code;

    /**
     * 页面id
     */
    private String pageId;

    /**
     * 父节点code
     */
    private String parentCode;

    /**
     * 节点顺序
     */
    private Integer childrenOrder;

    /**
     * 子节点
     */
    private JSONArray children;

    /**
     * 组件
     */
    private JSONArray components;

    /**
     * 组件ids
     */
    private String componentIds;

    /**
     * 前端显示用json
     */
    private JSONObject styles;
}
