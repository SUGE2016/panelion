package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.MapsPage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-14:40
 */
@Repository
public interface PageRepository extends JpaRepository<MapsPage, String>, JpaSpecificationExecutor<MapsPage> {

    List<MapsPage> findAllByAppId(String appId);

    List<MapsPage> findAllByIsRemovedFalse();
}
