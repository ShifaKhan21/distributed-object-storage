package com.objectstorage.upload;

import com.objectstorage.identity.AuthenticatedUser;
import com.objectstorage.upload.DirectMultipartService.ConfirmPartResult;
import com.objectstorage.upload.DirectMultipartService.PresignedPartDto;
import com.objectstorage.upload.DirectMultipartService.TransferConfigDto;
import com.objectstorage.upload.MultipartUploadService.CompleteResult;
import com.objectstorage.upload.MultipartUploadService.InitiateCommand;
import com.objectstorage.upload.MultipartUploadService.InitiateResult;
import com.objectstorage.upload.MultipartUploadService.MultipartSessionDto;
import com.objectstorage.upload.MultipartUploadService.PartUploadResult;
import com.objectstorage.upload.MultipartUploadService.ResumableSessionItemDto;
import com.objectstorage.upload.MultipartUploadService.UploadPartCommand;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Authenticated, CSRF-protected application-proxied multipart & resumable upload endpoints.
 *
 * Never accepts raw provider upload IDs or storage object keys from clients, and never exposes
 * them in JSON responses.
 */
@RestController
@RequestMapping("/api/v1/uploads/multipart")
class MultipartUploadController {

    private final MultipartUploadService multipartService;
    private final DirectMultipartService directMultipartService;
    private final MultipartVerificationWorker verificationWorker;

    MultipartUploadController(MultipartUploadService multipartService,
                              DirectMultipartService directMultipartService,
                              MultipartVerificationWorker verificationWorker) {
        this.multipartService = Objects.requireNonNull(multipartService);
        this.directMultipartService = Objects.requireNonNull(directMultipartService);
        this.verificationWorker = Objects.requireNonNull(verificationWorker);
    }

    record PresignPartRequest(
            Long expectedPartSizeBytes,
            @NotBlank(message = "partSha256 is required.")
            String partSha256
    ) {
    }

    record ConfirmPartRequest(
            String etag,
            String partSha256
    ) {
    }

    @GetMapping("/config")
    ResponseEntity<TransferConfigDto> getTransferConfig(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        return ResponseEntity.ok(directMultipartService.getTransferConfig());
    }

    record InitiateRequest(
            @NotBlank(message = "filename is required.")
            String filename,
            @NotNull(message = "expectedSizeBytes is required.")
            @Positive(message = "expectedSizeBytes must be positive.")
            Long expectedSizeBytes,
            @NotBlank(message = "expectedSha256 is required.")
            String expectedSha256,
            String contentType,
            String duplicatePolicy,
            UUID targetFileId,
            Integer partSizeBytes
    ) {
    }

    @PostMapping
    ResponseEntity<MultipartSessionDto> initiate(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody InitiateRequest request) {
        Objects.requireNonNull(principal, "Authenticated principal is required");

        InitiateResult result = multipartService.initiate(new InitiateCommand(
                principal.userId(),
                request.filename(),
                request.expectedSizeBytes(),
                request.expectedSha256(),
                request.contentType(),
                request.duplicatePolicy(),
                request.targetFileId(),
                ifMatch,
                idempotencyKey,
                request.partSizeBytes()));

        MultipartSessionDto body = result.session();
        URI location = URI.create("/api/v1/uploads/multipart/" + body.uploadId());
        return ResponseEntity
                .status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .location(location)
                .body(body);
    }

    @GetMapping
    ResponseEntity<List<ResumableSessionItemDto>> listResumable(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        return ResponseEntity.ok(multipartService.listResumableSessions(principal.userId()));
    }

    @GetMapping("/{uploadId}")
    ResponseEntity<MultipartSessionDto> getSession(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        return ResponseEntity.ok(multipartService.getSession(principal.userId(), uploadId));
    }

    @PutMapping("/{uploadId}/parts/{partNumber}")
    ResponseEntity<PartUploadResult> uploadPart(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId,
            @PathVariable("partNumber") int partNumber,
            @RequestHeader(value = "X-Expected-Part-Size", required = false) String expectedPartSize,
            @RequestHeader(value = "X-Part-SHA256", required = false) String expectedPartSha256,
            @RequestHeader(value = "X-Content-Type", required = false) String declaredContentType,
            HttpServletRequest request) throws IOException {
        Objects.requireNonNull(principal, "Authenticated principal is required");

        PartUploadResult result = multipartService.uploadPart(new UploadPartCommand(
                principal.userId(),
                uploadId,
                partNumber,
                expectedPartSize,
                request.getContentLengthLong(),
                expectedPartSha256,
                declaredContentType,
                request.getInputStream()));
        return ResponseEntity.ok(result);
    }

    @PostMapping("/{uploadId}/parts/{partNumber}/presign")
    ResponseEntity<PresignedPartDto> presignPart(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId,
            @PathVariable("partNumber") int partNumber,
            @Valid @RequestBody PresignPartRequest request) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        PresignedPartDto signed = directMultipartService.presignPart(
                principal.userId(),
                uploadId,
                partNumber,
                request.expectedPartSizeBytes(),
                request.partSha256());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Pragma", "no-cache")
                .body(signed);
    }

    @PostMapping("/{uploadId}/parts/{partNumber}/confirm")
    ResponseEntity<ConfirmPartResult> confirmPart(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId,
            @PathVariable("partNumber") int partNumber,
            @RequestBody(required = false) ConfirmPartRequest request) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        ConfirmPartResult result = directMultipartService.confirmPart(
                principal.userId(),
                uploadId,
                partNumber,
                request != null ? request.partSha256() : null,
                request != null ? request.etag() : null);
        return ResponseEntity.ok(result);
    }

    @PostMapping("/{uploadId}/pause")
    ResponseEntity<Void> pause(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        multipartService.recordPause(principal.userId(), uploadId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{uploadId}/resume")
    ResponseEntity<MultipartSessionDto> resume(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        return ResponseEntity.ok(multipartService.resume(principal.userId(), uploadId));
    }

    @PostMapping("/{uploadId}/complete")
    ResponseEntity<MultipartSessionDto> complete(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        CompleteResult result = multipartService.complete(principal.userId(), uploadId);
        URI location = URI.create("/api/v1/uploads/multipart/" + result.session().uploadId());
        // Wake async verification promptly when enabled (no-op if disabled in tests).
        if (result.httpStatus() == 202) {
            verificationWorker.triggerAsyncWake();
        }
        return ResponseEntity
                .status(result.httpStatus())
                .location(location)
                .body(result.session());
    }

    @DeleteMapping("/{uploadId}")
    ResponseEntity<Void> cancel(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable("uploadId") UUID uploadId) {
        Objects.requireNonNull(principal, "Authenticated principal is required");
        multipartService.cancel(principal.userId(), uploadId);
        return ResponseEntity.noContent().build();
    }
}
