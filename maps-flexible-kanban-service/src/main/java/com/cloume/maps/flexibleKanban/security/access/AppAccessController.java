package com.cloume.maps.flexibleKanban.security.access;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/access")
public class AppAccessController {
    private final AppAccess access;

    public AppAccessController(AppAccess access) {
        this.access = access;
    }

    @GetMapping("/mode")
    public Map<String, String> mode() {
        return Map.of("mode", access.controlled() ? "controlled" : "shared");
    }

    @GetMapping("/apps/{appId}/grants")
    public List<Map<String, Object>> grants(@PathVariable String appId) {
        return access.grants(appId);
    }

    @PutMapping("/apps/{appId}/grants/{subject}")
    public Map<String, Boolean> replace(
            @PathVariable String appId,
            @PathVariable String subject,
            @RequestBody Set<AppAccess.Operation> operations) {
        access.replace(appId, subject, operations);
        return Map.of("updated", true);
    }
}
