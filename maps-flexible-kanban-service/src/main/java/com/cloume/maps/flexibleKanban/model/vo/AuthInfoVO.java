package com.cloume.maps.flexibleKanban.model.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;


@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class AuthInfoVO {

    private String user_id;
    private String access_token;
    private String expires_in;
    private String id_token;
    private String notBeforePolicy;
    private String refresh_expires_in;
    private String refresh_token;
    private String scope;
    private String session_state;
    private String token_type;
    private String username;
}
