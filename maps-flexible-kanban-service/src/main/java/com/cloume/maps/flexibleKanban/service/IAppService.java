package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.App;
import com.cloume.maps.flexibleKanban.model.PanelForPage;
import com.cloume.maps.flexibleKanban.model.PanelWidgetRelation;
import com.cloume.maps.flexibleKanban.model.client.AppClient;
import org.springframework.data.domain.Page;

import java.util.List;

/**
 * @ClassName IAppService
 * @Description
 * @Author gyy
 * @Date 2022/9/28 15:16
 */
public interface IAppService extends IBaseService<App> {
    Page<App> list(Boolean isRemoved, Boolean isRelease, String name, int page, int size,String appType);

    RestResponse<?> publishApp(String id);

    Page<AppClient> findAppVolist(Boolean isRemoved, Boolean isRelease, String name, int page, int size,String appType);

    List<PanelForPage> findAllPanelByPageId(String id);

    List<PanelWidgetRelation> findAllWidgetByPanelId(String id);

    RestResponse<?> updateApp(String appId, App body, Long expectedVersion);

    void deleteAppVoResult(String appId);

    RestResponse<?> createApp(App body);
}
