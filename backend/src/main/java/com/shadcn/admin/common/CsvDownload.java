package com.shadcn.admin.common;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class CsvDownload {
    private CsvDownload() {}

    @FunctionalInterface
    public interface Rows {
        void write(CSVPrinter csv) throws IOException;
    }

    public static ResponseEntity<byte[]> response(String filename, String[] header, Rows rows) {
        var output = new StringWriter();
        try (var csv = CSVFormat.RFC4180.builder().setHeader(header).get().print(output)) {
            rows.write(csv);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        return ResponseEntity.ok()
                .headers(headers -> headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build()))
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(output.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static String safeCell(String value) {
        String trimmed = value.stripLeading();
        if (value.startsWith("\t") || value.startsWith("\r") || value.startsWith("\n")
                || (!trimmed.isEmpty() && "=+-@＝＋－＠".indexOf(trimmed.charAt(0)) >= 0)) {
            return "'" + value;
        }
        return value;
    }
}
