package com.cloume.maps.flexibleKanban.model.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@Data
public class Target {

    @ApiModelProperty("AppId")
    private String appId;

    @ApiModelProperty("PageId")
    private String pageId;

    @ApiModelProperty("Widget id")
    private String widgetId;

}
