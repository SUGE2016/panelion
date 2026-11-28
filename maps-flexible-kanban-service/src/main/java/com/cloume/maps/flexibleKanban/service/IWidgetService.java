package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.model.view.WidgetView;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import org.springframework.data.domain.Page;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-16:09
 */
public interface IWidgetService extends IBaseService<Widget> {
    List<Widget> findByGroup(String group);

    WidgetView toView(Widget widget);

    List<Widget> findByGroupId(String groupId);

    Page<Widget> list(String name, int page, int size);

    List<Widget> findByGroupName(String groupName);

    int commitEvent(EventVo eventVo);
}
