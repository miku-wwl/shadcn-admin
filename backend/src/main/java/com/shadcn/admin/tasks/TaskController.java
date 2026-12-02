package com.shadcn.admin.tasks;

import com.shadcn.admin.security.Identity;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/tasks")
@PreAuthorize("hasAnyRole('superadmin', 'admin', 'manager')")
class TaskController {
    private final TaskService tasks;
    private final TaskCsv csv;

    TaskController(TaskService tasks, TaskCsv csv) {
        this.tasks = tasks;
        this.csv = csv;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    List<TaskView> list() {
        return tasks.list();
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    TaskView get(@PathVariable String id) {
        return tasks.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TaskView create(@AuthenticationPrincipal Identity actor, @RequestBody @Valid TaskCommands.Write fields) {
        return tasks.create(actor, fields);
    }

    @PatchMapping("/{id}")
    TaskView update(@AuthenticationPrincipal Identity actor, @PathVariable String id,
                    @RequestBody @Valid TaskCommands.Patch fields) {
        return tasks.update(actor, id, fields);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Identity actor, @PathVariable String id) {
        tasks.delete(actor, id);
    }

    @PostMapping("/bulk-update")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void bulkUpdate(@AuthenticationPrincipal Identity actor, @RequestBody @Valid TaskCommands.BulkUpdate fields) {
        tasks.bulkUpdate(actor, fields);
    }

    @PostMapping("/bulk-delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void bulkDelete(@AuthenticationPrincipal Identity actor, @RequestBody @Valid TaskCommands.BulkDelete fields) {
        tasks.bulkDelete(actor, fields.ids());
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Imported importTasks(@AuthenticationPrincipal Identity actor, @RequestParam("file") MultipartFile file) {
        return new Imported(tasks.importRows(actor, csv.read(file)));
    }

    @GetMapping("/export")
    @PreAuthorize("isAuthenticated()")
    ResponseEntity<byte[]> export(@RequestParam(required = false) List<String> ids) {
        return csv.download(tasks.export(ids));
    }

    record Imported(int imported) {}
}
