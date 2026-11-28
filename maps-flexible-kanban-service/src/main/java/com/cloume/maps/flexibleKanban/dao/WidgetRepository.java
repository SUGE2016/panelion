package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.Widget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-16:05
 */
@Repository
public interface WidgetRepository extends JpaRepository<Widget, String>, JpaSpecificationExecutor<Widget> {
    List<Widget> findAllByGroupNameLikeAndIsRemovedFalseOrderByCreatedTimeDesc(String group);

    List<Widget> findAllByGroupIdLikeAndIsRemovedFalseOrderByCreatedTimeDesc(String groupId);

    List<Widget> findAllByIsRemovedFalse();
}
