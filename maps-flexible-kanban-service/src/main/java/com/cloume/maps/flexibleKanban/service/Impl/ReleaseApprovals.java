package com.cloume.maps.flexibleKanban.service.Impl;

import static com.cloume.maps.flexibleKanban.service.Impl.WorkflowDrafts.*;

import com.cloume.maps.flexibleKanban.dao.AppRepository;
import com.cloume.maps.flexibleKanban.model.ReleaseApproval;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.service.Impl.WorkflowReleaseController.Command;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
class ReleaseApprovals {
    private final EntityManager em;
    private final AppRepository apps;
    private final WorkflowDrafts drafts;
    private final AppAccess access;

    // Invoked under the App publication lock, after checking the current deployment and draft.
    Optional<Map<String, Object>> pending(Command input, String key, String payload, String actor) {
        if (!access.requiresApproval(input.appId())) return Optional.empty();
        if (!access.controlled()) AppAccess.deny();
        var row = em.find(ReleaseApproval.class, key);
        if (row == null) {
            row =
                    new ReleaseApproval(
                            key,
                            payload,
                            input.appId(),
                            actor,
                            input.expectedRevision(),
                            input.validationDigest(),
                            input.previousPublishedRevision());
            em.persist(row);
        }
        if (!row.getPayloadHash().equals(payload)) throw stale();
        if (!Boolean.TRUE.equals(row.getApproved())) return Optional.of(view(row));
        if (!"admin".equals(row.getReviewer())
                && (!access.allows(row.getReviewer(), input.appId(), AppAccess.Operation.manage)
                        || !access.allows(
                                row.getReviewer(), input.appId(), AppAccess.Operation.edit)
                        || !access.allows(
                                row.getReviewer(), input.appId(), AppAccess.Operation.read)))
            AppAccess.deny();
        return Optional.empty();
    }

    private ReleaseApproval lookup(String app, String id) {
        if (!access.controlled() || !access.requiresApproval(app)) AppAccess.deny();
        drafts.editor(app);
        var row = em.find(ReleaseApproval.class, id);
        if (row == null || !app.equals(row.getAppId())) throw missing();
        if (!access.current().getName().equals(row.getApplicant()))
            access.require(app, AppAccess.Operation.manage);
        return row;
    }

    Map<String, Object> read(String app, String id) {
        return view(lookup(app, id));
    }

    @Transactional
    public Map<String, Object> decide(WorkflowReleaseController.Decision input) {
        if (input.appId() == null || input.approvalId() == null || input.approved() == null)
            throw invalid();
        access.require(input.appId(), AppAccess.Operation.manage);
        if (apps.lockPublication(input.appId()) != 1) throw missing();
        var row = lookup(input.appId(), input.approvalId());
        var actor = access.current().getName();
        if (actor.equals(row.getApplicant())) AppAccess.deny();
        if (!row.getRevision().equals(input.expectedRevision())
                || !row.getValidationDigest().equals(input.validationDigest())) throw stale();
        if (row.getApproved() != null) {
            if (!actor.equals(row.getReviewer()) || !row.getApproved().equals(input.approved()))
                throw stale();
            return view(row);
        }
        if (!drafts.load(input.appId()).revision().equals(row.getRevision())) throw stale();
        row.decide(actor, input.approved());
        return view(row);
    }

    private Map<String, Object> view(ReleaseApproval row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appId", row.getAppId());
        result.put("approvalId", row.getRequestHash());
        result.put("applicant", row.getApplicant());
        result.put("revision", row.getRevision());
        result.put("validationDigest", row.getValidationDigest());
        result.put("operation", row.getRestoredFrom() == null ? "publish" : "rollback");
        if (row.getRestoredFrom() != null)
            result.put("previousPublishedRevision", row.getRestoredFrom());
        if (row.getReviewer() != null) result.put("reviewer", row.getReviewer());
        result.put(
                "status",
                row.getApproved() == null
                        ? "approval_required"
                        : row.getApproved() ? "approved" : "rejected");
        return result;
    }
}
