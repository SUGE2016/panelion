package com.cloume.maps.flexibleKanban.security.access;

import com.cloume.maps.flexibleKanban.dao.AppRepository;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
public class AppAccess {
    public enum Operation {
        read,
        execute,
        edit,
        publish,
        manage,
        pageSend,
        broadcast
    }

    private final boolean controlled;
    private final JdbcTemplate jdbc;
    private final AppRepository apps;

    public AppAccess(
            @Value("${kanban.access.mode:shared}") String mode,
            JdbcTemplate jdbc,
            AppRepository apps) {
        if (!Set.of("shared", "controlled").contains(mode))
            throw new IllegalArgumentException("Invalid kanban.access.mode");
        this.controlled = mode.equals("controlled");
        this.jdbc = jdbc;
        this.apps = apps;
    }

    @PostConstruct
    public void initialize() {
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS app_access_grant (app_id VARCHAR(128) NOT NULL, subject"
                        + " VARCHAR(128) NOT NULL, operation VARCHAR(16) NOT NULL, PRIMARY"
                        + " KEY(app_id,subject,operation))");
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS page_access_limit (app_id VARCHAR(128) NOT NULL,"
                        + " page_id VARCHAR(128) NOT NULL, subject VARCHAR(128) NOT NULL, can_read"
                        + " INTEGER NOT NULL, can_execute INTEGER NOT NULL, PRIMARY"
                        + " KEY(app_id,page_id,subject))");
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS app_handler_grant (app_id VARCHAR(128) NOT NULL,"
                        + " handler_id VARCHAR(255) NOT NULL, PRIMARY KEY(app_id,handler_id))");
    }

    /** Handler identity is independent of the adapter. Admin rights never expand an app grant. */
    public record HandlerScope(boolean shared, Set<String> ids) {
        public boolean allows(String id) {
            return shared || (id != null && ids.contains(id));
        }

        public void require(String id) {
            if (!allows(id)) deny();
        }
    }

    public HandlerScope handlerScope(String appId) {
        if (!controlled) return new HandlerScope(true, Set.of());
        if (appId == null || appId.isBlank()) deny();
        return new HandlerScope(
                false,
                Set.copyOf(
                        jdbc.queryForList(
                                "SELECT handler_id FROM app_handler_grant WHERE app_id=?",
                                String.class,
                                appId)));
    }

    private void checkHandlerAdmin(String appId) {
        requireAdmin();
        if (!controlled)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Shared access mode");
        if (apps.findById(appId).filter(a -> !Boolean.TRUE.equals(a.getIsRemoved())).isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    public Set<String> handlerGrants(String appId) {
        checkHandlerAdmin(appId);
        return new TreeSet<>(handlerScope(appId).ids());
    }

    @Transactional
    public void replaceHandlerGrants(String appId, Set<String> ids) {
        checkHandlerAdmin(appId);
        for (String id : ids)
            if (id == null || id.isBlank() || !id.equals(id.strip()) || id.length() > 255)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid handler ID");
        jdbc.update("DELETE FROM app_handler_grant WHERE app_id=?", appId);
        for (String id : ids)
            jdbc.update("INSERT INTO app_handler_grant(app_id,handler_id) VALUES(?,?)", appId, id);
    }

    @Value("${kanban.publish.approval.apps:}")
    private String policy;

    public boolean requiresApproval(String id) {
        return java.util.Arrays.stream(policy.split(","))
                .map(String::trim)
                .anyMatch(s -> s.equals("*") || s.equals(id));
    }

    public boolean controlled() {
        return controlled;
    }

    public Authentication current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return auth;
    }

    public boolean admin() {
        return current().getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ADMIN"));
    }

    public void requireAdmin() {
        if (!admin()) deny();
    }

    public boolean allows(String subject, String appId, Operation operation) {
        if (!controlled) return true;
        if (subject == null || appId == null) return false;
        return Boolean.TRUE.equals(
                jdbc.queryForObject(
                        "SELECT COUNT(*)>0 FROM app_access_grant WHERE app_id=? AND subject=? AND"
                                + " operation=?",
                        Boolean.class,
                        appId,
                        subject,
                        operation.name()));
    }

    public boolean allowsCurrent(String appId, Operation operation) {
        return !controlled || admin() || allows(current().getName(), appId, operation);
    }

    public void require(String appId, Operation operation) {
        if (appId == null || appId.isBlank()) deny();
        if (!allowsCurrent(appId, operation)) deny();
        // Whole-App writes can merge, replace or publish hidden resources.
        if ((operation == Operation.edit || operation == Operation.publish)
                && !hiddenPages(appId).isEmpty()) deny();
    }

    public Set<String> hiddenPages(String appId) {
        if (!controlled || admin()) return Set.of();
        return Set.copyOf(
                jdbc.queryForList(
                        "SELECT page_id FROM page_access_limit WHERE app_id=? AND subject=? AND"
                                + " can_read=0",
                        String.class,
                        appId,
                        current().getName()));
    }

    public boolean allowsPage(String subject, String appId, String pageId, Operation operation) {
        if (!controlled) return true;
        if (!allows(subject, appId, operation)
                || (operation == Operation.execute && !allows(subject, appId, Operation.read)))
            return false;
        return jdbc
                .queryForList(
                        "SELECT can_read,can_execute FROM page_access_limit WHERE app_id=? AND"
                                + " page_id=? AND subject=?",
                        appId,
                        pageId,
                        subject)
                .stream()
                .allMatch(
                        row ->
                                ((Number) row.get("can_read")).intValue() == 1
                                        && (operation != Operation.execute
                                                || ((Number) row.get("can_execute")).intValue()
                                                        == 1));
    }

    public List<Map<String, Object>> limits(String app, String page) {
        require(app, Operation.manage);
        if (!controlled) deny();
        return jdbc.queryForList(
                "SELECT subject, can_read, can_execute FROM page_access_limit WHERE app_id=? AND"
                        + " page_id=? ORDER BY subject",
                app,
                page);
    }

    @Transactional
    public void limit(String app, String page, String subject, Set<Operation> permissions) {
        require(app, Operation.manage);
        if (!controlled) deny();
        if (subject.isBlank()
                || subject.length() > 128
                || (permissions != null
                        && (!EnumSet.of(Operation.read, Operation.execute).containsAll(permissions)
                                || (!permissions.isEmpty()
                                        && !permissions.contains(Operation.read)))))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        jdbc.update(
                "DELETE FROM page_access_limit WHERE app_id=? AND page_id=? AND subject=?",
                app,
                page,
                subject);
        if (permissions != null) {
            jdbc.update(
                    "INSERT INTO page_access_limit(app_id,page_id,subject,can_read,can_execute)"
                            + " VALUES(?,?,?,?,?)",
                    app,
                    page,
                    subject,
                    permissions.contains(Operation.read) ? 1 : 0,
                    permissions.contains(Operation.execute) ? 1 : 0);
            if (permissions.isEmpty())
                jdbc.update(
                        "UPDATE workflow_subscription SET revoked=1 WHERE app_id=? AND page_id=?"
                                + " AND subject=?",
                        app,
                        page,
                        subject);
        }
    }

    public List<String> readableApps() {
        return allowedApps(Operation.read);
    }

    public List<String> allowedApps(Operation operation) {
        if (!controlled || admin()) return null;
        return jdbc.queryForList(
                "SELECT app_id FROM app_access_grant WHERE subject=? AND operation=?",
                String.class,
                current().getName(),
                operation.name());
    }

    public List<Map<String, Object>> grants(String appId) {
        if (!controlled) requireAdmin();
        else require(appId, Operation.manage);
        return jdbc.queryForList(
                "SELECT subject,operation FROM app_access_grant WHERE app_id=? ORDER BY"
                        + " subject,operation",
                appId);
    }

    @Transactional
    public void replace(String appId, String subject, Set<Operation> operations) {
        // Grant management is restricted even in shared mode; switching mode must not activate
        // forged grants.
        if (!controlled) requireAdmin();
        else require(appId, Operation.manage);
        if (subject == null
                || subject.isBlank()
                || subject.length() > 128
                || apps.findById(appId).isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        jdbc.update("DELETE FROM app_access_grant WHERE app_id=? AND subject=?", appId, subject);
        if (controlled && !operations.contains(Operation.read))
            jdbc.update(
                    "UPDATE workflow_subscription SET revoked=1 WHERE app_id=? AND subject=?",
                    appId,
                    subject);
        for (Operation op : operations)
            jdbc.update(
                    "INSERT INTO app_access_grant(app_id,subject,operation) VALUES(?,?,?)",
                    appId,
                    subject,
                    op.name());
    }

    public static void deny() {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "App access denied");
    }
}
