package com.cloume.maps.flexibleKanban.model.view;

import com.alibaba.fastjson.JSONObject;

import lombok.Data;

@Data
public class ShellEmbedItemView {
    private String id;
    private String appId;
    private boolean blocked;
    private String name;
    private String icon;
    private Boolean visible;
    private JSONObject embed;
    private Integer sortOrder;
}
