package com.shadcn.admin.tasks;

import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.common.CsvDownload;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.io.UncheckedIOException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.DuplicateHeaderMode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class TaskCsv {
    private static final int MAX_ROWS = 500;
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final List<String> COLUMNS = List.of("title", "status", "label", "priority");
    private static final String[] EXPORT_COLUMNS = {"id", "title", "status", "label", "priority"};
    private final Validator validator;

    TaskCsv(Validator validator) {
        this.validator = validator;
    }

    List<ImportRow> read(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw ApiProblem.invalid("file", "Choose a nonempty CSV file of at most 2 MB.");
        }
        var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT);
        try (var input = new PushbackReader(new InputStreamReader(file.getInputStream(), decoder))) {
            int first = input.read();
            if (first != -1 && first != 0xfeff) {
                input.unread(first);
            }
            try (var csv = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true)
                    .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW).get().parse(input)) {
                var headers = csv.getHeaderNames();
                boolean hasId = headers.contains("id");
                if (!headers.containsAll(COLUMNS) || headers.size() != COLUMNS.size() + (hasId ? 1 : 0)) {
                    throw ApiProblem.invalid("file", "Expected title,status,label,priority and an optional id column.");
                }
                var rows = new ArrayList<ImportRow>();
                var errors = new LinkedHashMap<String, String>();
                var ids = new HashSet<String>();
                for (var record : csv) {
                    if (record.getRecordNumber() > MAX_ROWS) {
                        throw ApiProblem.invalid("file", "Import at most 500 tasks at a time.");
                    }
                    long row = record.getRecordNumber() + 1;
                    if (!record.isConsistent()) {
                        errors.put("row " + row, "The number of columns does not match the header.");
                        continue;
                    }
                    String id = hasId ? record.get("id").strip() : "";
                    if (!id.isEmpty() && (!id.matches(TaskCommands.ID) || !ids.add(id))) {
                        errors.put("row " + row + ".id", "Use a unique identifier such as TASK-1001, or leave it blank.");
                    }
                    var fields = new TaskCommands.Write(record.get("title").strip(), record.get("status").strip(),
                            record.get("label").strip(), record.get("priority").strip());
                    validator.validate(fields).forEach(error ->
                            errors.put("row " + row + "." + error.getPropertyPath(), error.getMessage()));
                    if (fields.title().indexOf(0) >= 0) {
                        errors.put("row " + row + ".title", "The title contains an invalid character.");
                    }
                    rows.add(new ImportRow(row, id, fields));
                }
                if (!errors.isEmpty()) {
                    throw new ApiProblem(HttpStatus.BAD_REQUEST, "Correct the CSV rows and import again.", errors);
                }
                if (rows.isEmpty()) {
                    throw ApiProblem.invalid("file", "The CSV file contains no tasks.");
                }
                return rows;
            }
        } catch (IOException | IllegalArgumentException | UncheckedIOException error) {
            throw ApiProblem.invalid("file", "Use valid UTF-8 CSV with well-formed rows and unique headers.");
        }
    }

    ResponseEntity<byte[]> download(List<TaskView> tasks) {
        return CsvDownload.response("tasks.csv", EXPORT_COLUMNS, csv -> {
            for (var task : tasks) {
                csv.printRecord(task.id(), CsvDownload.safeCell(task.title()), task.status(), task.label(), task.priority());
            }
        });
    }

    record ImportRow(long number, String id, TaskCommands.Write fields) {}
}
