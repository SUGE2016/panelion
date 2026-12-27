package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter;
import com.cloume.maps.flexibleKanban.workflow.routing.RequestContext;

import java.util.function.Consumer;

/** A deployment can reject an incompatible binding before an execution is registered. */
public interface ScopedHandlerAdapter {
    Prepared prepare(HandlerDescriptor handler, JSONObject config);

    /** A probe may confirm an existing execution, never launch one. No payload or callback key. */
    enum Confirmation { UNKNOWN, ACCEPTED, CANCELLED }

    interface Control {
        default String destination() { return ""; }
        default Confirmation verify(RequestContext context) { return Confirmation.UNKNOWN; }
        default boolean canCancel() { return false; }
        default Confirmation cancel(RequestContext context) { throw new UnsupportedOperationException(); }
    }

    record Prepared(String identity, Dispatch dispatch, Control control) {
        public Prepared(String identity, Dispatch dispatch) {
            this(identity, dispatch, new Control() {});
        }
    }

    @FunctionalInterface
    interface Dispatch {
        void send(
                RequestContext context,
                JSONObject input,
                ReplyRouter.Dispatch ticket,
                Consumer<ReplyRouter.Result> reply);
    }
}
