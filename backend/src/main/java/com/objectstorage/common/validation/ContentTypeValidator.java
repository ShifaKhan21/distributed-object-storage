package com.objectstorage.common.validation;

import com.objectstorage.common.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Streaming-friendly content validator enforcing the approved 10-type allow-list:
 * PDF, TXT, CSV, PNG, JPG/JPEG, WEBP, DOCX, XLSX, PPTX, MP4.
 *
 * Inspects actual header bytes (never trusts declared MIME types or extensions blindly),
 * rejects executable/script signatures (MZ, ELF, Mach-O, shebang, HTML/SVG), and avoids
 * buffering entire files or invoking unsafe parsers.
 */
public final class ContentTypeValidator {

    private static final Map<String, String> EXTENSION_TO_MIME = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("txt", "text/plain"),
            Map.entry("csv", "text/csv"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("mp4", "video/mp4")
    );

    private static final Set<String> OOXML_EXTENSIONS = Set.of("docx", "xlsx", "pptx");

    private ContentTypeValidator() {
    }

    /**
     * Validates extension allow-list and real magic bytes from a bounded header buffer.
     *
     * @return the canonical server-validated MIME type
     */
    public static String validate(String sanitizedFilename, String declaredContentType, byte[] header, int headerLen) {
        String ext = FilenameSanitizer.extensionOf(sanitizedFilename);
        String canonicalMime = EXTENSION_TO_MIME.get(ext);
        if (canonicalMime == null) {
            throw unsupported("File type is not supported.");
        }
        if (headerLen <= 0) {
            throw unsupported("Empty file content cannot be validated.");
        }
        if (looksExecutable(header, headerLen)) {
            throw unsupported("Executable or script content is not allowed.");
        }

        boolean matches = switch (ext) {
            case "pdf" -> startsWith(header, headerLen, new byte[]{'%', 'P', 'D', 'F', '-'});
            case "png" -> startsWith(header, headerLen,
                    new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
            case "jpg", "jpeg" -> headerLen >= 3
                    && (header[0] & 0xFF) == 0xFF
                    && (header[1] & 0xFF) == 0xD8
                    && (header[2] & 0xFF) == 0xFF;
            case "webp" -> headerLen >= 12
                    && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
            case "mp4" -> headerLen >= 8
                    && header[4] == 'f' && header[5] == 't' && header[6] == 'y' && header[7] == 'p';
            case "docx", "xlsx", "pptx" -> isZipContainer(header, headerLen);
            case "txt", "csv" -> isSafeTextHeader(header, headerLen);
            default -> false;
        };

        if (!matches) {
            throw unsupported("File content does not match the allowed file type.");
        }

        // If client explicitly declared a MIME type, reject glaringly inconsistent declarations.
        if (declaredContentType != null && !declaredContentType.isBlank()) {
            String normalizedDeclared = declaredContentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
            if (!"application/octet-stream".equals(normalizedDeclared)
                    && !normalizedDeclared.equals(canonicalMime)
                    && !(OOXML_EXTENSIONS.contains(ext) && "application/zip".equals(normalizedDeclared))
                    && !("csv".equals(ext) && "text/plain".equals(normalizedDeclared))) {
                throw unsupported("Declared content type does not match file content.");
            }
        }
        return canonicalMime;
    }

    private static boolean looksExecutable(byte[] h, int len) {
        // PE/DOS MZ, ELF, Mach-O, Java class, shebang
        if (len >= 2 && h[0] == 'M' && h[1] == 'Z') {
            return true;
        }
        if (len >= 4 && h[0] == 0x7F && h[1] == 'E' && h[2] == 'L' && h[3] == 'F') {
            return true;
        }
        if (len >= 2 && h[0] == '#' && h[1] == '!') {
            return true;
        }
        if (len >= 4
                && (h[0] & 0xFF) == 0xCA && (h[1] & 0xFF) == 0xFE
                && (h[2] & 0xFF) == 0xBA && (h[3] & 0xFF) == 0xBE) {
            return true;
        }
        return false;
    }

    private static boolean isZipContainer(byte[] h, int len) {
        return len >= 4
                && h[0] == 'P' && h[1] == 'K'
                && ((h[2] == 0x03 && h[3] == 0x04) || (h[2] == 0x05 && h[3] == 0x06));
    }

    private static boolean isSafeTextHeader(byte[] h, int len) {
        // Reject NUL bytes (binary masquerading as .txt/.csv) and common active markup headers.
        for (int i = 0; i < len; i++) {
            int b = h[i] & 0xFF;
            if (b == 0x00) {
                return false;
            }
        }
        String sample = new String(h, 0, Math.min(len, 512), StandardCharsets.UTF_8)
                .trim().toLowerCase(Locale.ROOT);
        return !sample.startsWith("<!doctype html")
                && !sample.startsWith("<html")
                && !sample.startsWith("<script")
                && !sample.startsWith("<svg");
    }

    private static boolean startsWith(byte[] h, int len, byte[] prefix) {
        if (len < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (h[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static ApiException unsupported(String detail) {
        return new ApiException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "unsupported-media-type",
                "Unsupported File Type",
                detail,
                "UNSUPPORTED_MEDIA_TYPE");
    }
}
