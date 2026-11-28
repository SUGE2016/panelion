package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.WidgetGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/7/1-9:56
 */
@Repository
public interface WidgetGroupRepository extends JpaRepository<WidgetGroup, String>, JpaSpecificationExecutor<WidgetGroup> {

    List<WidgetGroup> findByNameAndIsRemoved(String name, Boolean isRemoved);
}
