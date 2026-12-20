package com.objectstorage.common.validation;

import com.objectstorage.common.exception.ApiException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ContentTypeValidatorTest {

    @Test
    void shouldAcceptValidPdfAndPngAndTextHeaders() {
        byte[] pdf = "%PDF-1.7\ncontent".getBytes(StandardCharsets.US_ASCII);
        assertEquals("application/pdf",
                ContentTypeValidator.validate("doc.pdf", "application/octet-stream", pdf, pdf.length));
        assertEquals("application/pdf",
                ContentTypeValidator.validate("doc.pdf", "application/pdf", pdf, pdf.length));

        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};
        assertEquals("image/png",
                ContentTypeValidator.validate("pic.png", "image/png", png, png.length));

        byte[] txt = "hello world\n".getBytes(StandardCharsets.UTF_8);
        assertEquals("text/plain",
                ContentTypeValidator.validate("notes.txt", "text/plain", txt, txt.length));

        byte[] csv = "id,name\n1,Alice\n".getBytes(StandardCharsets.UTF_8);
        assertEquals("text/csv",
                ContentTypeValidator.validate("data.csv", "text/csv", csv, csv.length));
    }

    @Test
    void shouldRejectDisallowedExtensions() {
        byte[] exe = "MZdummy".getBytes(StandardCharsets.US_ASCII);
        ApiException ex = assertThrows(ApiException.class,
                () -> ContentTypeValidator.validate("malware.exe", "application/octet-stream", exe, exe.length));
        assertEquals(415, ex.getStatus().value());
    }

    @Test
    void shouldRejectExecutableDisguisedAsPdf() {
        byte[] mz = new byte[]{'M', 'Z', (byte) 0x90, 0x00, 0x03, 0x00};
        assertThrows(ApiException.class,
                () -> ContentTypeValidator.validate("report.pdf", "application/pdf", mz, mz.length));

        byte[] elf = new byte[]{0x7F, 'E', 'L', 'F', 0x02, 0x01};
        assertThrows(ApiException.class,
                () -> ContentTypeValidator.validate("report.pdf", "application/pdf", elf, elf.length));
    }

    @Test
    void shouldRejectMismatchedMagicBytesAndHtmlOrSvgInTxt() {
        byte[] fakePdf = "not really a pdf".getBytes(StandardCharsets.UTF_8);
        assertThrows(ApiException.class,
                () -> ContentTypeValidator.validate("fake.pdf", "application/pdf", fakePdf, fakePdf.length));

        byte[] html = "<!doctype html><html><body>x</body></html>".getBytes(StandardCharsets.UTF_8);
        assertThrows(ApiException.class,
                () -> ContentTypeValidator.validate("evil.txt", "text/plain", html, html.length));

        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".getBytes(StandardCharsets.UTF_8);
        assertThrows(ApiException.class,
                () -> ContentTypeValidator.validate("evil.csv", "text/csv", svg, svg.length));
    }

    @Test
    void shouldRejectGlaringDeclaredMimeMismatch() {
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        assertThrows(ApiException.class,
                () -> ContentTypeValidator.validate("pic.png", "application/pdf", png, png.length));
    }
}
