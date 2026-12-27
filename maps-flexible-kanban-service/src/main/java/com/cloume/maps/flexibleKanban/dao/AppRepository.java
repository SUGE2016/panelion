package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.App;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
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

    // Serialize both publishing entry points without incrementing the draft edit clock.
    @Modifying(clearAutomatically = true)
    @Query("update App a set a.releaseVersion = a.releaseVersion where a.id = ?1 and a.isRemoved = false")
    int lockPublication(String id);

    // Claim the edit before reading the draft. The row stays locked until the save commits.
    @Modifying(clearAutomatically = true)
    @Query("update App a set a.lastUpdateTime = case when a.lastUpdateTime >= ?3 "
            + "then a.lastUpdateTime + 1L else ?3 end "
            + "where a.id = ?1 and a.isRemoved = false and (?2 is null or a.lastUpdateTime = ?2)")
    int claimEdit(String id, Long expectedVersion, long now);
}
