package com.cloume.maps.flexibleKanban.controller;


import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.model.vo.UserInfoVO;
import com.cloume.maps.flexibleKanban.service.IUserService;
import com.cloume.maps.flexibleKanban.utils.JsonFileUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/user")
public class UserController {

    @Autowired
    private IUserService userService;

    @GetMapping("/detail")
    public RestResponse<?> createAuthenticationToken(@RequestParam String userID) {
        UserInfo userInfo = userService.find(userID);
        if (userInfo == null) {
            return RestResponse.bad(-1, "用户不存在");
        }
        Map<String, Object> data = JsonFileUtils.readJsonFileToMap("authorities.json");
        UserInfoVO userInfoVO =  UserInfoVO.builder()
                .username(userInfo.getUserName())
                .name(userInfo.getUserName())
                .user_id(userInfo.getId())
                .authorities(data)
                .build();
        return RestResponse.good(userInfoVO);
    }
}
