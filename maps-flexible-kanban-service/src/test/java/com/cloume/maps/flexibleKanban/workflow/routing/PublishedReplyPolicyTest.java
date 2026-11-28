package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

class PublishedReplyPolicyTest {
    private final PublishedReplyPolicy.Resources resources =
            mock(PublishedReplyPolicy.Resources.class);
    private final PublishedReplyPolicy policy = new PublishedReplyPolicy(resources);
    private final Identity actor = new Identity("alice", "authenticated-session");
    private final Target source = new Target("app", "page", "button", "v1");
    private final Target output = new Target("app", "page", "details", "v1");
    private final Subscription subscription =
            new Subscription("server-tab", actor, source, Instant.MAX);
    private final RequestContext context =
            new RequestContext(
                    "r",
                    "e",
                    actor,
                    subscription,
                    source,
                    "binding",
                    "calculate",
                    "binding-v1",
                    Map.of("done", output),
                    Instant.MAX);
    private final PublishedReplyPolicy.Binding binding =
            new PublishedReplyPolicy.Binding(
                    "binding", "calculate", "binding-v1", source, context.outputs());

    @Test
    void defaultsToDenyWithNoResourceOrGrant() {
        assertFalse(policy.canExecute(context));
        assertFalse(policy.canReceive(actor, subscription, output));
        assertFalse(policy.validateOutput(context, "done", "{}"));
    }

    @Test
    void requiresPublishedBindingSessionAndExecuteGrantTogether() {
        when(resources.publishedBinding(actor, source, "binding", "binding-v1"))
                .thenReturn(binding);
        assertFalse(policy.canExecute(context));
        when(resources.active(actor, subscription)).thenReturn(true);
        assertFalse(policy.canExecute(context));
        when(resources.allowed(actor, source, "execute")).thenReturn(true);
        assertTrue(policy.canExecute(context));
        when(resources.publishedBinding(actor, source, "binding", "binding-v1")).thenReturn(null);
        assertFalse(policy.canExecute(context));
    }

    @Test
    void rejectsChangedRevisionSourceOrOutputMapping() {
        when(resources.active(actor, subscription)).thenReturn(true);
        when(resources.allowed(actor, source, "execute")).thenReturn(true);
        for (PublishedReplyPolicy.Binding wrong :
                new PublishedReplyPolicy.Binding[] {
                    new PublishedReplyPolicy.Binding(
                            "binding", "calculate", "binding-v2", source, context.outputs()),
                    new PublishedReplyPolicy.Binding(
                            "binding", "calculate", "binding-v1", output, context.outputs()),
                    new PublishedReplyPolicy.Binding(
                            "binding", "calculate", "binding-v1", source, Map.of("done", source))
                }) {
            when(resources.publishedBinding(actor, source, "binding", "binding-v1"))
                    .thenReturn(wrong);
            assertFalse(policy.canExecute(context));
            assertFalse(policy.validateOutput(context, "done", "{}"));
        }
    }

    @Test
    void rechecksReadPermissionAndSubscriptionWhenReplaying() {
        when(resources.active(actor, subscription)).thenReturn(true);
        when(resources.allowed(actor, output, "read")).thenReturn(true);
        assertTrue(policy.canReceive(actor, subscription, output));
        assertFalse(policy.canReceive(new Identity("bob", "s"), subscription, output));
        assertFalse(
                policy.canReceive(
                        actor, subscription, new Target("app", "other-page", "details", "v1")));
        when(resources.allowed(actor, output, "read")).thenReturn(false);
        assertFalse(policy.canReceive(actor, subscription, output));
        when(resources.allowed(actor, output, "read")).thenReturn(true);
        when(resources.active(actor, subscription)).thenReturn(false);
        assertFalse(policy.canReceive(actor, subscription, output));
    }

    @Test
    void validatesOnlyDeclaredOutputsAgainstThePublishedSchema() {
        when(resources.publishedBinding(actor, source, "binding", "binding-v1"))
                .thenReturn(binding);
        assertFalse(policy.validateOutput(context, "done", "{}"));
        when(resources.validOutput(binding, "done", "{}")).thenReturn(true);
        assertTrue(policy.validateOutput(context, "done", "{}"));
        assertFalse(policy.validateOutput(context, "other", "{}"));
    }
}
