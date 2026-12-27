package com.cloume.maps.flexibleKanban.model;

import com.alibaba.fastjson.JSONObject;
import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

/**
 * @ClassName App
 * @Description
 * @Author gyy
 * @Date 2022/9/28 15:11
 */
@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class App extends BaseResource {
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
     * 是否发布  开启
     */
    private Boolean isRelease=false;

    /**
     * url
     */
    private String homeUrl;

   /* *
     * 发布的版本号
     * */
    private Integer releaseVersion=0;

    /**
     * 是否有新的版本发布
     */
    private Boolean isNewVersion=false;


    /**
     * 属性
     */
    @Transient
    private JSONObject stats = new JSONObject();

    /**
     * 属性
     */
    @Column(columnDefinition = "text")
    private String statsString = "{}";
}
