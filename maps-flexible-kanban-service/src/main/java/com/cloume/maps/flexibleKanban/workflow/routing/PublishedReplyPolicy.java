package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import java.util.Map;
import java.util.Objects;

/** Checks the current authoritative resource graph and published binding on each operation. */
public final class PublishedReplyPolicy implements ReplyRouter.Policy {
    public record Binding(
            String id,
            String eventName,
            String revision,
            Target source,
            Map<String, Target> outputs) {
        public Binding {
            requireId(id);
            requireId(eventName);
            requireId(revision);
            Objects.requireNonNull(source);
            outputs = Map.copyOf(outputs);
        }
    }

    public interface Resources {
        /** Returns null for removed, disabled, unpublished or inaccessible bindings. */
        Binding publishedBinding(
                Identity identity, Target source, String bindingId, String bindingRevision);

        /**
         * Checks live session, exact resource ancestry/revision and the requested operation grant.
         */
        boolean allowed(Identity identity, Target target, String operation);

        /**
         * Checks that this server-issued subscription is still active and belongs to the identity.
         */
        boolean active(Identity identity, Subscription subscription);

        /** Validate against the server's fixed output schema for this published binding. */
        boolean validOutput(Binding binding, String output, String json);
    }

    private final Resources resources;

    public PublishedReplyPolicy(Resources resources) {
        this.resources = Objects.requireNonNull(resources);
    }

    @Override
    public boolean canExecute(RequestContext context) {
        Binding binding =
                resources.publishedBinding(
                        context.identity(),
                        context.source(),
                        context.bindingId(),
                        context.bindingRevision());
        return matches(context, binding)
                && resources.active(context.identity(), context.subscription())
                && resources.allowed(context.identity(), context.source(), "execute");
    }

    @Override
    public boolean canReceive(Identity identity, Subscription subscription, Target target) {
        return identity.equals(subscription.identity())
                && subscription.page().samePage(target)
                && resources.active(identity, subscription)
                && resources.allowed(identity, target, "read");
    }

    @Override
    public boolean validateOutput(RequestContext context, String output, String json) {
        Binding binding =
                resources.publishedBinding(
                        context.identity(),
                        context.source(),
                        context.bindingId(),
                        context.bindingRevision());
        return matches(context, binding)
                && binding.outputs().containsKey(output)
                && resources.validOutput(binding, output, json);
    }

    private static boolean matches(RequestContext context, Binding binding) {
        return binding != null
                && context.bindingId().equals(binding.id())
                && context.eventName().equals(binding.eventName())
                && context.bindingRevision().equals(binding.revision())
                && context.source().equals(binding.source())
                && context.outputs().equals(binding.outputs());
    }
}
