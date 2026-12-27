package com.cloume.maps.flexibleKanban.model;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.Data;

import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-15:19
 */
@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class PanelForPage extends BaseResource{

    /**
     * 名称
     */
    private String name ;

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
    private String routedEventString ;

    private JSONObject extensions = new JSONObject();

    public void updateNameWithCode() {
        if (name != null && !name.trim().isEmpty()) {
            return;
        }
        int underscoreIndex = code.indexOf('_');
        if (underscoreIndex != -1) {
            String codeSuffix = code.substring(underscoreIndex);
            // 更新name属性为“面板”+拼接code属性第一个出现“_”后面的值
            name = "面板" + codeSuffix;
        } else {
            // 如果code中没有“_”，则保持name原样或根据需要设置默认处理方式
            name = "面板";
        }
    }
}
