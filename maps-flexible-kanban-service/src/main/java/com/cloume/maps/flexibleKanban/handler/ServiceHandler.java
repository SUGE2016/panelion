package com.cloume.maps.flexibleKanban.handler;

import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;

/**
 * Handler implemented inside kanban-service. Not a workflow.
 */
public interface ServiceHandler {

    HandlerDescriptor descriptor();

    int execute(EventVo event, PageRoute route);
}
