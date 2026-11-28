package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.client.PanelForPageClient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @ClassName PanelForPageClientRepository
 * @Description
 * @Author gyy
 * @Date 2023/6/14 11:40
 */
public interface PanelForPageClientRepository extends JpaRepository<PanelForPageClient, String>, JpaSpecificationExecutor<PanelForPageClient> {
    List<PanelForPageClient> findAllByPageIdAndIsRemovedFalse(String id);

    PanelForPageClient findTopByPageIdAndParentCodeIsNullAndIsRemovedFalse(String id);

    List<PanelForPageClient> findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(String code, String pageId);

    List<PanelForPageClient> findAllByPageId(String id);

    @Transactional
    @Modifying
    @Query(value = "update PanelForPageClient set isRemoved=true where id=?1 ")
    void deletePanelForPageVoById(String id);
}
