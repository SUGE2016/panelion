package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.MapsPage;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.client.MapsPageClient;
import org.springframework.data.domain.Page;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-16:06
 */
public interface IPageService extends IBaseService<MapsPage> {

    Page<MapsPage> list(Boolean isRemoved, Boolean disableSelect, String name, String appId, int page, int size);

    Page<PageRoute> findPageRoute(String appId, String pageId, String widgetId, String eventName, int page, int size);

    PageRoute createdPageRoute(PageRoute body);

    List<MapsPage> queryByappId(String appId);

    List<PageRoute> queryByappIdandpageId(String appId, String pageId);

    void deletePageRoute(PageRoute pageRoute);

    PageRoute queryBywidgetId(String widgetId, String panelId);

    void updatePageRoute(String appId, String pageId);

    Page<MapsPageClient> findMapsPageVolist(Boolean isRemoved, Boolean disableSelect, String name, String appId, int page, int size);

    RestResponse<?> deleteByPageRouteId(String pageRouteId);

    PageRoute queryByEventNameAndWidgetId(String eventName,String widgetId);
}
