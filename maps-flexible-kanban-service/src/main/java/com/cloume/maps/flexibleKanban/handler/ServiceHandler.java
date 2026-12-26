package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.function.Consumer;

/** Handler implemented inside kanban-service. Not a workflow. */
public interface ServiceHandler {

    HandlerDescriptor descriptor();

    int execute(EventVo event, PageRoute route);

    /**
     * In-process handlers receive business data only. The host validates and routes every result.
     */
    interface Scoped extends ServiceHandler, ScopedHandlerAdapter {
        void handle(JSONObject input, JSONObject args, Consumer<ReplyRouter.Result> reply);

        @Override
        default int execute(EventVo event, PageRoute route) {
            return EventResult.EXECUTE_FAILED;
        }

        @Override
        default Prepared prepare(HandlerDescriptor handler, JSONObject config) {
            if (config.containsKey("workflowRevision"))
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Pinned workflow requires republishing");
            JSONObject args = new JSONObject();
            for (String key : handler.getArgs())
                if (config.containsKey(key)) args.put(key, config.get(key));
            return new Prepared(
                    "local:" + handler.getId(),
                    (context, input, ticket, reply) -> handle(input, args, reply));
        }
    }
}
