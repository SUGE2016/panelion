package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.App;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * @ClassName AppRepository
 * @Description
 * @Author gyy
 * @Date 2022/9/28 15:18
 */
@Repository
public interface AppRepository extends JpaRepository<App, String>, JpaSpecificationExecutor<App> {
    List<App> findAllByIsRemovedFalse();
}
