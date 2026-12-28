package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.config.KanbanAuthSsoProperties;
import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.model.dto.UserInfoDTO;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.service.IUserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/auth")
public class AuthController {

    @Resource
    private IUserService userService;
    @Resource
    private PasswordEncoder passwordEncoder;
    @Resource
    private AuthTokenService authTokenService;
    @Resource
    private KanbanAuthSsoProperties ssoProperties;

    @Resource
    private com.cloume.maps.flexibleKanban.security.EditorDelegation editor;

    @PostMapping("/delegations")
    public java.util.Map<String,Object> delegate(HttpServletRequest request, java.security.Principal principal) {
        return editor.issue(principal.getName(), request.getHeader("Authorization"));
    }

    @PostMapping("/login")
    public RestResponse<?> login(@RequestBody UserInfoDTO user) {
        if (ssoProperties.isEnabled() && ssoProperties.isDisableLocalLogin()) {
            return RestResponse.bad(-1, "local login disabled; use GET /auth/sso/authorize");
        }
        if (user.getUsername() == null || user.getPassword() == null) {
            return RestResponse.bad(-1, "用户名或密码错误");
        }
        UserInfo userInfo = userService.findByUserName(user.getUsername());
        if (userInfo == null || !passwordEncoder.matches(user.getPassword(), userInfo.getPassWord())) {
            return RestResponse.bad(-1, "用户名或密码错误");
        }
        if (user.getPurpose() != null) {
            if (!com.cloume.maps.flexibleKanban.security.EditorDelegation.PURPOSE.equals(user.getPurpose()))
                return RestResponse.bad(-400, "Unsupported purpose");
            return RestResponse.good(editor.issue(userInfo.getUserName(), null));
        }
        return RestResponse.good(authTokenService.issue(userInfo, Boolean.TRUE.equals(user.getRemember())));
    }

    @PostMapping("/logout")
    public RestResponse<?> logout(HttpServletRequest request) {
        if (!authTokenService.revokePresented(request.getHeader("Authorization"))) {
            return RestResponse.bad(-403, "未登录");
        }
        return RestResponse.good(null);
    }

    @PostMapping("/register")
    public RestResponse<?> register(@RequestBody UserInfo userInfo) {
        UserInfo result = userService.findByUserName(userInfo.getUserName());
        if (result != null) {
            return RestResponse.bad(-1, "用户已存在");
        }
        userInfo.setPassWord(passwordEncoder.encode(userInfo.getPassWord()));
        UserInfo save = userService.save(userInfo);
        if (save == null) {
            return RestResponse.bad(-1, "新增用户失败");
        }
        return RestResponse.good(null);
    }
}
