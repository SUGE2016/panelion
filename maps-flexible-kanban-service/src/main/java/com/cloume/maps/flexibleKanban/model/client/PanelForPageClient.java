package com.cloume.maps.flexibleKanban.model.client;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Transient;

/**
 * @ClassName PanelForPageClient
 * @Description PanelForPageClient客户端
 * @Author gyy
 * @Date 2023/6/14 11:27
 */

@Entity
@Data
public class PanelForPageClient {

    /**
     * 唯一标识id
     */
    @Id
    private String id;

    /**
     * 创建时间
     */
    @ApiModelProperty(hidden = true)
    private Long createdTime = System.currentTimeMillis();


    /**
     * 最近一次更新时间
     */
    @ApiModelProperty(hidden = true)
    private Long lastUpdateTime = System.currentTimeMillis();

    /**
     * 最近一次更新时间
     */
    @ApiModelProperty(hidden = true)
    private Boolean isRemoved = false;

    /**
     * 名称
     */
    private String name = "面板1";

    /**
     * 编码
     */
    private String code = "1";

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
    @Transient
    private JSONArray children = new JSONArray();

    /**
     * 组件
     */
    @Transient
    private JSONArray components = new JSONArray();

    /**
     * 组件ids
     */
    @jakarta.persistence.Column(columnDefinition = "text")
    private String componentIds = "";

    /**
     * 前端显示用jsonString
     */
    @jakarta.persistence.Column(columnDefinition = "text")
    private String stylesString = "{\"border\":1,\"display\":\"\",\"height\":100,\"padding\":1,\"width\":100}";

    /**
     * 前端显示用json
     */
    @Transient
    private JSONObject styles;

    /**
     * 路由事件
     */
    @Transient
    private JSONObject routedEvent = new JSONObject();

    /**
     * 前端显示用jsonString
     */
    private String routedEventString;

    private JSONObject extensions = new JSONObject();
}
