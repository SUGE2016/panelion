package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.ViewerShellEmbed;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ViewerShellEmbedRepository extends JpaRepository<ViewerShellEmbed, String> {
    public List<ViewerShellEmbed> findByScopeKeyAndIsRemovedFalseOrderBySortOrderAscCreatedTimeAsc(
            String scope);

    public Optional<ViewerShellEmbed> findByScopeKeyAndMenuKey(String scope, String menuId);
}
