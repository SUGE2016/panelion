package com.cloume.maps.flexibleKanban.model.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UserInfoVO {
    private String department;
    private String name;
    private String user_id;
    private String username;
    private Map<String, Object> authorities;
}
