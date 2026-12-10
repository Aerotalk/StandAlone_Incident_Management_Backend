package com.grivetyglobals.invoiceiq.service;

import com.grivetyglobals.invoiceiq.entity.File;
import com.grivetyglobals.invoiceiq.exception.BusinessValidationException;
import com.grivetyglobals.invoiceiq.exception.ResourceNotFoundException;
import com.grivetyglobals.invoiceiq.repository.FileRepository;
import com.grivetyglobals.invoiceiq.security.SecurityUtils;
import com.grivetyglobals.invoiceiq.security.TenantAccessGuard;
import org.apache.tika.Tika;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * AUD-003, AUD-004, AUD-007, AUD-010:
 * Hardened file storage service:
 *  - Strict extension & Apache Tika magic-byte MIME allowlist (blocks HTML/SVG/JS/executables)
 *  - Path-traversal-safe module regex validation (^[a-z0-9_-]{1,40}$)
 *  - Enforced file size cap
 *  - S3 Server-Side Encryption (AES256 or KMS) when S3 enabled; isolated local storage fallback in sandbox mode
 *  - TenantAccessGuard enforcement on download
 *  - Zero raw S3Exception message leakage
 */
@Service
public class FileService {

    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private static final Pattern SAFE_MODULE_PATTERN = Pattern.compile("^[a-z0-9_-]{1,40}$");
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".pdf", ".png", ".jpg", ".jpeg", ".webp", ".csv", ".xlsx", ".xls", ".docx", ".doc", ".txt"
    );
    private static final Set<String> ALLOWED_MIMES = Set.of(
            "application/pdf",
            "image/png",
            "image/jpeg",
            "image/webp",
            "text/csv",
            "text/plain",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/msword",
            "application/x-tika-ooxml",
            "application/x-tika-msoffice"
    );
    private static final Set<String> BLOCKED_MIMES = Set.of(
            "text/html", "application/xhtml+xml", "image/svg+xml",
            "application/javascript", "text/javascript", "application/x-sh",
            "application/x-msdownload", "application/x-executable", "application/xml", "text/xml"
    );

    private final FileRepository fileRepository;
    private final TenantAccessGuard tenantAccessGuard;
    private final AuditService auditService;
    private final S3Client s3Client;
    private final Tika tika = new Tika();

    @Value("${cloud.s3.enabled:false}")
    private boolean s3Enabled;

    @Value("${cloud.s3.bucket-name:}")
    private String bucketName;

    @Value("${cloud.s3.kms-key-id:}")
    private String kmsKeyId;

    @Value("${app.storage.local-dir:./local-storage}")
    private String localStorageDir;

    @Value("${app.storage.max-file-size-bytes:10485760}")
    private long maxFileSizeBytes;

    public FileService(
            FileRepository fileRepository,
            TenantAccessGuard tenantAccessGuard,
            AuditService auditService,
            @Autowired(required = false) S3Client s3Client) {
        this.fileRepository = fileRepository;
        this.tenantAccessGuard = tenantAccessGuard;
        this.auditService = auditService;
        this.s3Client = s3Client;
    }

    @Transactional
    public File uploadFile(MultipartFile multipartFile, UUID uploadedBy, String module) {
        if (multipartFile == null || multipartFile.isEmpty()) {
            throw new BusinessValidationException("Cannot upload an empty file.");
        }
        if (multipartFile.getSize() > maxFileSizeBytes) {
            throw new BusinessValidationException("File exceeds maximum allowed size of " + (maxFileSizeBytes / (1024 * 1024)) + " MB.");
        }

        String rawFilename = multipartFile.getOriginalFilename() != null ? multipartFile.getOriginalFilename() : "file";
        String sanitizedOriginalName = sanitizeFilename(rawFilename);
        String extension = extractLowerExtension(sanitizedOriginalName);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BusinessValidationException("File type '" + extension + "' is not permitted.");
        }

        String safeModule = (module == null || module.isBlank()) ? "general" : module.trim().toLowerCase(Locale.ROOT);
        if (!SAFE_MODULE_PATTERN.matcher(safeModule).matches()) {
            throw new BusinessValidationException("Invalid module identifier.");
        }

        byte[] bytes;
        try {
            bytes = multipartFile.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read uploaded file content.", e);
        }

        // Magic-byte MIME verification via Apache Tika
        String detectedMime = tika.detect(bytes, sanitizedOriginalName);
        if (detectedMime == null || BLOCKED_MIMES.contains(detectedMime.toLowerCase(Locale.ROOT))
                || !ALLOWED_MIMES.contains(detectedMime.toLowerCase(Locale.ROOT))) {
            throw new BusinessValidationException("File content MIME type is not permitted.");
        }

        UUID organizationId = null;
        try {
            organizationId = SecurityUtils.getCurrentOrganizationId();
        } catch (Exception ignored) {}

        String storedFilename = UUID.randomUUID() + extension;
        String orgPath = organizationId != null ? organizationId.toString() : "system";
        String yearMonth = YearMonth.now().toString();
        String storagePath = orgPath + "/" + safeModule + "/" + yearMonth + "/" + storedFilename;

        if (s3Enabled && s3Client != null) {
            uploadToS3(storagePath, detectedMime, bytes);
        } else {
            uploadToLocalStorage(storagePath, bytes);
        }

        File file = File.builder()
                .originalName(sanitizedOriginalName)
                .storedName(storedFilename)
                .mimeType(detectedMime)
                .fileSize((long) bytes.length)
                .storagePath(storagePath)
                .organizationId(organizationId)
                .uploadedBy(uploadedBy)
                .build();

        File saved = fileRepository.save(file);
        auditService.logActivity("FILE_UPLOADED", "Uploaded file to module " + safeModule,
                saved.getId(), "File", uploadedBy, organizationId);
        return saved;
    }

    private void uploadToS3(String storagePath, String mimeType, byte[] bytes) {
        try {
            PutObjectRequest.Builder builder = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(storagePath)
                    .contentType(mimeType);
            if (kmsKeyId != null && !kmsKeyId.isBlank()) {
                builder.serverSideEncryption(ServerSideEncryption.AWS_KMS).ssekmsKeyId(kmsKeyId);
            } else {
                builder.serverSideEncryption(ServerSideEncryption.AES256);
            }
            s3Client.putObject(builder.build(), RequestBody.fromBytes(bytes));
        } catch (S3Exception e) {
            log.error("S3 upload failed key={} statusCode={}", storagePath, e.statusCode());
            throw new IllegalStateException("File storage operation failed.");
        }
    }

    private void uploadToLocalStorage(String storagePath, byte[] bytes) {
        try {
            Path root = Paths.get(localStorageDir).toAbsolutePath().normalize();
            Path target = root.resolve(storagePath).normalize();
            if (!target.startsWith(root)) {
                throw new BusinessValidationException("Invalid storage path.");
            }
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException e) {
            log.error("Local file storage write failed path={}", storagePath, e);
            throw new IllegalStateException("File storage operation failed.");
        }
    }

    public InputStream getFileInputStream(UUID fileId) {
        File file = getAuthorizedFileMetadata(fileId);
        if (s3Enabled && s3Client != null) {
            try {
                GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                        .bucket(bucketName)
                        .key(file.getStoragePath())
                        .build();
                return s3Client.getObject(getObjectRequest);
            } catch (S3Exception e) {
                log.error("S3 download failed fileId={} statusCode={}", fileId, e.statusCode());
                throw new IllegalStateException("Unable to retrieve file.");
            }
        } else {
            try {
                Path root = Paths.get(localStorageDir).toAbsolutePath().normalize();
                Path target = root.resolve(file.getStoragePath()).normalize();
                if (!target.startsWith(root) || !Files.exists(target)) {
                    throw new ResourceNotFoundException("File not found.");
                }
                return new ByteArrayInputStream(Files.readAllBytes(target));
            } catch (IOException e) {
                log.error("Local file read failed fileId={}", fileId, e);
                throw new IllegalStateException("Unable to retrieve file.");
            }
        }
    }

    public List<File> getUserFiles(UUID userId) {
        return fileRepository.findAllByUploadedByOrderByUploadedAtDesc(userId);
    }

    public List<File> getUserFilesByModule(UUID userId, String module) {
        if (module == null || !SAFE_MODULE_PATTERN.matcher(module.trim().toLowerCase(Locale.ROOT)).matches()) {
            throw new BusinessValidationException("Invalid module filter.");
        }
        return fileRepository.findAllByUploadedByAndStoragePathContainingOrderByUploadedAtDesc(userId, module.trim().toLowerCase(Locale.ROOT));
    }

    @Cacheable(value = "fileMetadata", key = "#fileId")
    public File getFileMetadata(UUID fileId) {
        return fileRepository.findById(fileId)
                .orElseThrow(() -> new ResourceNotFoundException("File not found."));
    }

    /**
     * AUD-003: Always verifies tenant ownership before serving metadata or stream.
     */
    public File getAuthorizedFileMetadata(UUID fileId) {
        File file = getFileMetadata(fileId);
        if (file.getOrganizationId() != null) {
            tenantAccessGuard.assertOrganizationAccess(file.getOrganizationId(), "File", file.getId());
        }
        return file;
    }

    public static String sanitizeFilename(String raw) {
        String base = Paths.get(raw.replace("\\", "/")).getFileName().toString();
        String cleaned = base.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (cleaned.length() > 120) {
            cleaned = cleaned.substring(cleaned.length() - 120);
        }
        return cleaned.isBlank() ? "document" : cleaned;
    }

    private static String extractLowerExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        if (idx < 0 || idx == filename.length() - 1) {
            return "";
        }
        return filename.substring(idx).toLowerCase(Locale.ROOT);
    }
}
