package com.cloume.maps.flexibleKanban.model;

import com.alibaba.fastjson.JSONObject;
import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

/**
 * 主题
 */
@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class Theme extends BaseResource {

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


    /**
     * appId
     */
    private String appId;

    /**
     * appId
     */
    private String pageId;
}
