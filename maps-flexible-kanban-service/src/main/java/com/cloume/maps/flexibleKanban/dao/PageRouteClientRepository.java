package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.client.PageRouteClient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @ClassName PageRouteClientRepository
 * @Description
 * @Author gyy
 * @Date 2023/6/14 11:39
 */
public interface PageRouteClientRepository extends JpaRepository<PageRouteClient, String>, JpaSpecificationExecutor<PageRouteClient> {
    List<PageRouteClient> findAllByAppId(String appId);
    List<PageRouteClient> findAllByAppIdAndFromPageId(String appId, String id);


    @Transactional
    @Modifying
    @Query(value = "update PageRouteClient set isRemoved=true where id=?1 ")
    void deletePageRouteVoById(String id);
}
