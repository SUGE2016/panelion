package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.PanelForPage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-15:30
 */
@Repository
public interface PanelForPageRepository extends JpaRepository<PanelForPage, String>, JpaSpecificationExecutor<PanelForPage> {
    List<PanelForPage> findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(String code, String pageId);

    List<PanelForPage> findAllByPageIdAndIsRemovedFalse(String id);

    PanelForPage findTopByPageIdAndParentCodeIsNullAndIsRemovedFalse(String id);

    List<PanelForPage> findAllByPageIdAndIsRemovedTrue(String pageId);

    List<PanelForPage> findAllByPageId(String id);
}
