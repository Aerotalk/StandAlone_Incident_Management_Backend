package com.grivetyglobals.invoiceiq.controller;

import com.grivetyglobals.invoiceiq.entity.File;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.exception.BusinessValidationException;
import com.grivetyglobals.invoiceiq.service.FileService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * AUD-003 & AUD-004:
 * Hardened file controller enforcing tenant isolation on download, safe Content-Disposition,
 * X-Content-Type-Options: nosniff, and Cache-Control: private, no-store, max-age=0.
 */
@RestController
@RequestMapping("/api/admin/files")
@RequiredArgsConstructor
public class FileController {

    private static final Set<String> SAFE_INLINE_IMAGES = Set.of("image/png", "image/jpeg", "image/webp");

    private final FileService fileService;

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/upload")
    public ResponseEntity<File> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "module", required = false) String module,
            @AuthenticationPrincipal User user) {
        UUID uploadedBy = (user != null) ? user.getId() : null;
        return ResponseEntity.ok(fileService.uploadFile(file, uploadedBy, module));
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/my-files")
    public ResponseEntity<List<File>> getMyFiles(
            @AuthenticationPrincipal User user,
            @RequestParam(required = false) String module) {
        if (user == null) {
            return ResponseEntity.status(401).build();
        }
        if (module != null && !module.isEmpty()) {
            return ResponseEntity.ok(fileService.getUserFilesByModule(user.getId(), module));
        }
        return ResponseEntity.ok(fileService.getUserFiles(user.getId()));
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{fileIdStr}")
    public ResponseEntity<StreamingResponseBody> downloadFile(@PathVariable String fileIdStr) {
        UUID fileId;
        try {
            fileId = UUID.fromString(fileIdStr.trim());
        } catch (IllegalArgumentException e) {
            throw new BusinessValidationException("Invalid file ID format.");
        }

        File metadata = fileService.getAuthorizedFileMetadata(fileId);
        InputStream inputStream = fileService.getFileInputStream(fileId);

        StreamingResponseBody responseBody = outputStream -> {
            try (inputStream) {
                inputStream.transferTo(outputStream);
            }
        };

        String safeFilename = FileService.sanitizeFilename(metadata.getOriginalName());
        String mime = metadata.getMimeType() != null ? metadata.getMimeType() : MediaType.APPLICATION_OCTET_STREAM_VALUE;
        String dispositionType = SAFE_INLINE_IMAGES.contains(mime) ? "inline" : "attachment";

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mime))
                .contentLength(metadata.getFileSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, dispositionType + "; filename=\"" + safeFilename + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
                .header("Pragma", "no-cache")
                .body(responseBody);
    }
}
