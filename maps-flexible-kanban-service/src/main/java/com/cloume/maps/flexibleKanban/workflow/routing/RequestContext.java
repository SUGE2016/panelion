package com.cloume.maps.flexibleKanban.workflow.routing;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/** Server-resolved context. Browser resource identifiers must be authorized before construction. */
public record RequestContext(
        String requestId,
        String executionId,
        Identity identity,
        Subscription subscription,
        Target source,
        String bindingId,
        String eventName,
        String bindingRevision,
        Map<String, Target> outputs,
        Instant deadline,
        String inputDigest,
        String handlerGrant) {
    public RequestContext(
            String requestId,
            String executionId,
            Identity identity,
            Subscription subscription,
            Target source,
            String bindingId,
            String eventName,
            String bindingRevision,
            Map<String, Target> outputs,
            Instant deadline) {
        this(
                requestId,
                executionId,
                identity,
                subscription,
                source,
                bindingId,
                eventName,
                bindingRevision,
                outputs,
                deadline,
                "",
                null);
    }

    public RequestContext {
        requireId(requestId);
        requireId(executionId);
        Objects.requireNonNull(identity);
        Objects.requireNonNull(subscription);
        Objects.requireNonNull(source);
        requireId(bindingId);
        requireId(eventName);
        requireId(bindingRevision);
        outputs = Map.copyOf(outputs);
        if (outputs.isEmpty() || outputs.size() > 64) {
            throw new IllegalArgumentException("outputs must contain 1 to 64 entries");
        }
        outputs.forEach(
                (name, target) -> {
                    requireId(name);
                    if (!source.samePage(target)) {
                        throw new IllegalArgumentException(
                                "reply targets must belong to the source page revision");
                    }
                });
        if (!identity.equals(subscription.identity()) || !source.samePage(subscription.page())) {
            throw new IllegalArgumentException(
                    "subscription does not belong to the request context");
        }
        Objects.requireNonNull(inputDigest);
        Objects.requireNonNull(deadline);
        if (deadline.isAfter(subscription.expiresAt())) {
            throw new IllegalArgumentException("request must expire before subscription");
        }
    }

    /** sessionId is derived from validated authentication, never from a browser instanceId. */
    public record Identity(String subject, String sessionId) {
        public Identity {
            requireId(subject);
            requireId(sessionId);
        }
    }

    public record Target(String appId, String pageId, String widgetId, String revision) {
        public Target {
            requireId(appId);
            requireId(pageId);
            requireId(widgetId);
            requireId(revision);
        }

        public boolean samePage(Target other) {
            return appId.equals(other.appId)
                    && pageId.equals(other.pageId)
                    && revision.equals(other.revision);
        }
    }

    /** Each browser tab receives a distinct subscription even when sharing a login session. */
    public record Subscription(String id, Identity identity, Target page, Instant expiresAt) {
        public Subscription {
            requireId(id);
            Objects.requireNonNull(identity);
            Objects.requireNonNull(page);
            Objects.requireNonNull(expiresAt);
        }
    }

    static void requireId(String value) {
        if (value == null
                || value.isBlank()
                || value.length() > 256
                || "*".equals(value)
                || value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("invalid identifier");
        }
    }
}
