package com.cloume.maps.flexibleKanban.model;

import com.alibaba.fastjson.JSONObject;
import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-14:30
 */
@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class MapsPage extends BaseResource {

    /**
     * 路由路径path
     */
    private String path;

    /**
     * appId
     */
    private String appId;

    /**
     * 名称
     */
    private String name;

    /**
     * 标题
     */
    private String title;

    /**
     * 是否禁用
     */
    private Boolean disabled;

    /**
     * 已废弃：布局模板功能已移除（2026-09），列仅为兼容旧数据保留，不再读写。
     */
    private String layoutId;

    /**
     * 面板集合
     */
    private String panels;

    /**
     * 页面过滤器
     */
    private String filters;

    /**
     * 样式相关属性
     */
    @Transient
    private JSONObject styles = new JSONObject();

    /**
     * 前端显示用jsonString
     */
    private String stylesString = "{\"border\":1,\"display\":\"\",\"height\":100,\"padding\":1,\"width\":100}";

    /**
     * 前端显示用json
     */
    @Transient
    private JSONObject options = new JSONObject();

    /**
     * 前端显示用jsonString
     */
    @Column(columnDefinition = "text")
    private String optionsString = "{}";

    /**
     * 属性  @Deprecated
     */
    @Transient
    private JSONObject navcomponent = new JSONObject();


    /**
     * 属性
     */
    private String navcomponentString = "{}";
}
