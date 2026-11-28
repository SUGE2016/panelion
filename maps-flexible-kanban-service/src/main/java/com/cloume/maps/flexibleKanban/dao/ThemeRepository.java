package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.Theme;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ThemeRepository extends JpaRepository<Theme, String>, JpaSpecificationExecutor<Theme> {
}
