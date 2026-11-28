package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.client.AppClient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/**
 * @ClassName AppClientRepository
 * @Description
 * @Author gyy
 * @Date 2023/6/13 18:22
 */
public interface AppClientRepository extends JpaRepository<AppClient, String>, JpaSpecificationExecutor<AppClient> {

    @Transactional
    @Modifying
    @Query(value = "update AppClient set isRemoved=true where id=?1 ")
    void deleteAppVoById(String appId);
}
