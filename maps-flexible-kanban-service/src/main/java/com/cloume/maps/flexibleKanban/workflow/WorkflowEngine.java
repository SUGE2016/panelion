package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.handler.HandlerDescriptor;
import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter;

import java.util.List;
import java.util.Set;

/**
 * A named, scoped execution backend. Implementations may be in-process. Describe operations
 * locally; perform network checks only for the selected operation in prepare.
 */
public interface WorkflowEngine extends ScopedHandlerAdapter {
    enum Capability {
        START,
        REVISION_GUARD,
        STATUS,
        CANCEL
    }

    String connectionId();

    List<HandlerDescriptor> handlers();

    default Set<Capability> capabilities() {
        return Set.of(Capability.START);
    }

    /** Reserved engines never expose handlers or perform I/O. */
    record Stub(String connectionId) implements WorkflowEngine {
        @Override
        public List<HandlerDescriptor> handlers() {
            return List.of();
        }

        @Override
        public Set<Capability> capabilities() {
            return Set.of();
        }

        @Override
        public Prepared prepare(HandlerDescriptor handler, JSONObject config) {
            throw new UnsupportedOperationException("Workflow engine is not installed");
        }
    }
}
