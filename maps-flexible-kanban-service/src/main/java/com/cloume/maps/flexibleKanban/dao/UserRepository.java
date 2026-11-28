package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.UserInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;


public interface UserRepository extends JpaRepository<UserInfo, String>, JpaSpecificationExecutor<UserInfo> {
    UserInfo findByUserName(String username);

}
