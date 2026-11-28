package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.Theme;

import java.util.List;

public interface IThemeService extends IBaseService<Theme>{
    RestResponse<?> editTheme(Theme body);

    List<Theme> findAllThemes(String name,Boolean isRemoved);

    RestResponse<?> deleteTheme(String id);
}
