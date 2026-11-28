package com.cloume.maps.flexibleKanban.model.vo;


import com.cloume.maps.flexibleKanban.model.dto.Target;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@Data
public class EventVo {

    @ApiModelProperty("时间戳操作时间")
    private Long timestamp;

    @ApiModelProperty("事件名称")
    private String eventName;

    @ApiModelProperty("事件可能传的参数")
    private Object data;

    @ApiModelProperty("事件id（创建个uuid）")
    private String eventId;

    @ApiModelProperty("打开柔性看板生成的uuid")
    private String instanceId;

    @ApiModelProperty("token")
    private String token;

    private Target target;
}
