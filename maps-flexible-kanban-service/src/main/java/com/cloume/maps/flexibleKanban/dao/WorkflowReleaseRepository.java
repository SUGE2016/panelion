package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.WorkflowRelease;

import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface WorkflowReleaseRepository extends Repository<WorkflowRelease, String> {
    Optional<WorkflowRelease> findById(String key);

    Optional<WorkflowRelease> findByAppIdAndReleaseVersion(String appId, int version);

    interface Receipt {
        int getReleaseVersion();

        long getPublishedAt();

        Integer getRestoredFrom();
    }

    List<Receipt> findByAppIdOrderByReleaseVersionDesc(String appId, Pageable page);
}
