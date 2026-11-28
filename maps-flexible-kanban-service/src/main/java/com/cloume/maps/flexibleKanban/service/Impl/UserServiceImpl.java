package com.cloume.maps.flexibleKanban.service.Impl;


import com.cloume.maps.flexibleKanban.dao.UserRepository;
import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.service.IUserService;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

@Service
public class UserServiceImpl implements IUserService {
    @Resource
    UserRepository userRepository;


    @Override
    public JpaRepository<UserInfo, String> getRepository() {
        return userRepository;
    }

    @Override
    public UserInfo create() {
        return new UserInfo();
    }


    @Override
    public UserInfo findByUserName(String username) {
        return userRepository.findByUserName(username);
    }

}
