package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.model.WidgetGroup;
import org.springframework.data.domain.Page;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/7/1-10:03
 */
public interface IWidgetGroupService extends IBaseService<WidgetGroup>{
    Page<WidgetGroup> list(String name, int page, int size);
}
