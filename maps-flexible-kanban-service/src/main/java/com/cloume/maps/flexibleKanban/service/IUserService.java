package com.cloume.maps.flexibleKanban.service;


import com.cloume.maps.flexibleKanban.model.UserInfo;

public interface IUserService extends IBaseService<UserInfo> {

    UserInfo findByUserName(String username);
}
