package com.cloume.maps.flexibleKanban.model.dto;

import lombok.Data;

@Data
public class UserInfoDTO {
    private String purpose;
    private String username;
    private String password;
    /** 勾选记住登录时为 true，签发长效令牌。 */
    private Boolean remember;
}
