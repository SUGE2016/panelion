package com.cloume.maps.flexibleKanban.security.access;

import com.amazonaws.services.s3.model.AmazonS3Exception;
import com.cloume.maps.flexibleKanban.config.S3Config;
import com.cloume.maps.flexibleKanban.dao.AppRepository;
import com.cloume.maps.flexibleKanban.response.RestResponse;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

/** The stored App ID and server-generated attachment ID determine the complete object key. */
@RestController
@RequestMapping("/api/v1/apps/{appId}/attachments")
public class AppAttachmentController {
    private final AppAccess access;
    private final AppRepository apps;
    private final S3Config storage;

    public AppAttachmentController(AppAccess access, AppRepository apps, S3Config storage) {
        this.access = access;
        this.apps = apps;
        this.storage = storage;
    }

    private void authorize(String appId, boolean writing) {
        if (!access.controlled()) AppAccess.deny();
        access.require(appId, AppAccess.Operation.read);
        if (writing) access.require(appId, AppAccess.Operation.edit);
        var app = apps.findById(appId).orElseThrow(AppResources::missing);
        if (Boolean.TRUE.equals(app.getIsRemoved()) || !appId.equals(app.getId()))
            throw AppResources.missing();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RestResponse<?> upload(
            @PathVariable String appId, @RequestPart("file") MultipartFile file) {
        authorize(appId, true);
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var id = UUID.randomUUID();
        try {
            storage.putAttachment(appId, id, file);
        } catch (Exception unavailable) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        return RestResponse.good(Map.of("id", id, "appId", appId, "size", file.getSize()));
    }

    @GetMapping("/{attachmentId}")
    public ResponseEntity<InputStreamResource> download(
            @PathVariable String appId, @PathVariable UUID attachmentId) {
        authorize(appId, false);
        try {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + attachmentId + "\"")
                    .header("X-Content-Type-Options", "nosniff")
                    .body(new InputStreamResource(storage.openAttachment(appId, attachmentId)));
        } catch (AmazonS3Exception missing) {
            if (missing.getStatusCode() == 404)
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (Exception unavailable) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
