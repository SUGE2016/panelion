package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.client.MapsPageClient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @ClassName PageClientRepository
 * @Description
 * @Author gyy
 * @Date 2023/6/14 11:37
 */
public interface PageClientRepository extends JpaRepository<MapsPageClient, String>, JpaSpecificationExecutor<MapsPageClient> {
    List<MapsPageClient> findAllByAppId(String appId);

    @Transactional
    @Modifying
    @Query(value = "update MapsPageClient set isRemoved=true where id=?1 ")
    void deleteMapsPageVoById(String id);
}
