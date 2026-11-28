package com.cloume.maps.flexibleKanban.model.client;

import com.alibaba.fastjson.JSONObject;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Transient;

/**
 * 主题颜色客户端
 */
@Entity
@Data
public class ThemeClient  {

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
     * 主题内容名称
     */
    private String name;

    /**
     * 主题内容是否禁用
     */
    private Boolean disabled=false;

    /**
     * 主题内容属性
     */
    @Transient
    private JSONObject global = new JSONObject();

    /**
     * 主题内容属性
     */
    @Column(columnDefinition = "text")
    private String globalString = "{}";
}
