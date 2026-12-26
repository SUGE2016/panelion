package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter;
import com.cloume.maps.flexibleKanban.workflow.routing.RequestContext;

import java.util.function.Consumer;

/** A deployment can reject an incompatible binding before an execution is registered. */
public interface ScopedHandlerAdapter {
    Prepared prepare(HandlerDescriptor handler, JSONObject config);

    record Prepared(String identity, Dispatch dispatch) {}

    @FunctionalInterface
    interface Dispatch {
        void send(
                RequestContext context,
                JSONObject input,
                ReplyRouter.Dispatch ticket,
                Consumer<ReplyRouter.Result> reply);
    }
}
