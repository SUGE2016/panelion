package com.cloume.maps.flexibleKanban.model.client;

import com.alibaba.fastjson.JSONObject;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Transient;

/**
 * @ClassName AppClient
 * @Description app客户端
 * @Author gyy
 * @Date 2023/6/13 18:09
 */

@Entity
@Data
public class AppClient {

    private Integer releaseVersion;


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
    private String name;

    /**
     * 类型
     */
    private String appType;

    /**
     * 备注
     */
    private String comment;

    /**
     * 是否发布
     */
    private Boolean isRelease;

    /**
     * url
     */
    private String homeUrl;

    /**
     * 属性
     */
    @Transient
    private JSONObject stats;


    /**
     * 属性
     */
    @Column(columnDefinition = "text")
    private String statsString = "{}";
}
