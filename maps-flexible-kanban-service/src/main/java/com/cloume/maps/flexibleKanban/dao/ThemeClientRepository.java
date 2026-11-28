package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.client.ThemeClient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ThemeClientRepository extends JpaRepository<ThemeClient, String>, JpaSpecificationExecutor<ThemeClient> {
}
