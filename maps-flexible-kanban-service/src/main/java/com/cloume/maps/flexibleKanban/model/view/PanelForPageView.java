package com.cloume.maps.flexibleKanban.model.view;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.BaseResource;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import org.hibernate.annotations.GenericGenerator;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/6/8-16:33
 */
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class PanelForPageView extends BaseResource {


    /**
     * 唯一标识id
     */
    @Id
    @GeneratedValue(generator = "system-uuid")
    @GenericGenerator(name = "system-uuid", strategy = "uuid")
    @ApiModelProperty(hidden = true)
    private String id;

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
    private JSONArray children = new JSONArray();

    /**
     * 子节点
     */
    private JSONArray components = new JSONArray();

    /**
     * 前端显示用json
     */
    private JSONObject styles;

    /**
     * 路由事件
     */
    private JSONObject routedEvent = new JSONObject();

    private JSONObject extensions = new JSONObject();

    /**
     * 有参构造
     */
    public PanelForPageView(String id, String name, String code,
                            String pageId, String parentCode, Integer
                                    childrenOrder, JSONArray children,
                            JSONArray components, JSONObject styles,
                            JSONObject routedEvent,JSONObject extensions) {
        this.name = name;
        this.code = code;
        this.pageId = pageId;
        this.parentCode = parentCode;
        this.childrenOrder = childrenOrder;
        this.children = children;
        this.components = components;
        this.styles = styles;
        this.routedEvent = routedEvent;
        this.id = id;
        this.extensions = extensions;
    }

    /**
     * 无参构造
     */
    public PanelForPageView() {
    }
}
