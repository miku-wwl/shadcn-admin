package com.shadcn.admin.tasks;

import com.shadcn.admin.audit.AuditLog;
import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import com.shadcn.admin.users.UserDirectory;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TaskService {
    private static final int LIMIT = 5000;
    private final TaskRepository tasks;
    private final JdbcClient jdbc;
    private final AuditLog audit;
    private final UserDirectory users;
    private final Clock clock;

    TaskService(TaskRepository tasks, JdbcClient jdbc, AuditLog audit, UserDirectory users, Clock clock) {
        this.tasks = tasks;
        this.jdbc = jdbc;
        this.audit = audit;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TaskView> list() {
        var page = tasks.findAll(PageRequest.of(0, LIMIT + 1, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"))));
        if (page.getNumberOfElements() > LIMIT) {
            throw ApiProblem.conflict("The task list exceeds the 5,000-row limit.");
        }
        return page.stream().map(Task::view).toList();
    }

    @Transactional(readOnly = true)
    public TaskView get(String id) {
        return tasks.findById(id).orElseThrow(() -> ApiProblem.missing("Task")).view();
    }

    @Transactional
    public TaskView create(Identity actor, TaskCommands.Write fields) {
        validateTitle(fields.title());
        users.lockCurrent(actor);
        lockIds();
        var task = tasks.save(new Task(nextId(Set.of()), fields, clock.instant()));
        audit.success(actor, "task.create", "task", task.id());
        return task.view();
    }

    @Transactional
    public TaskView update(Identity actor, String id, TaskCommands.Patch fields) {
        if (fields.title() != null) {
            validateTitle(fields.title());
        }
        users.lockCurrent(actor);
        var task = lockTask(id);
        task.update(fields, clock.instant());
        audit.success(actor, "task.update", "task", id);
        return task.view();
    }

    @Transactional
    public void delete(Identity actor, String id) {
        users.lockCurrent(actor);
        tasks.delete(lockTask(id));
        audit.success(actor, "task.delete", "task", id);
    }

    @Transactional
    public void bulkUpdate(Identity actor, TaskCommands.BulkUpdate fields) {
        if (fields.status() == null && fields.label() == null && fields.priority() == null) {
            throw ApiProblem.invalid("status", "Supply a status, label or priority to update.");
        }
        users.lockCurrent(actor);
        var now = clock.instant();
        for (var task : lockTasks(fields.ids())) {
            task.updateBulk(fields, now);
            audit.success(actor, "task.update", "task", task.id());
        }
        audit.success(actor, "task.bulk-update", "task", null);
    }

    @Transactional
    public void bulkDelete(Identity actor, List<String> ids) {
        users.lockCurrent(actor);
        for (var task : lockTasks(ids)) {
            tasks.delete(task);
            audit.success(actor, "task.delete", "task", task.id());
        }
        audit.success(actor, "task.bulk-delete", "task", null);
    }

    @Transactional
    public int importRows(Identity actor, List<TaskCsv.ImportRow> rows) {
        users.lockCurrent(actor);
        lockIds();
        var explicit = rows.stream().map(TaskCsv.ImportRow::id).filter(id -> !id.isEmpty()).collect(Collectors.toSet());
        var existing = tasks.findAllById(explicit).stream().map(Task::id).collect(Collectors.toSet());
        if (!existing.isEmpty()) {
            var errors = rows.stream().filter(row -> existing.contains(row.id()))
                    .collect(Collectors.toMap(row -> "row " + row.number() + ".id", row -> "This task ID already exists."));
            throw new ApiProblem(HttpStatus.CONFLICT, "The import contains existing task identifiers.", errors);
        }
        var now = clock.instant();
        for (var row : rows) {
            String id = row.id().isEmpty() ? nextId(explicit) : row.id();
            tasks.save(new Task(id, row.fields(), now));
            audit.success(actor, "task.create", "task", id);
        }
        audit.success(actor, "task.import", "task", null);
        return rows.size();
    }

    @Transactional(readOnly = true)
    public List<TaskView> export(List<String> ids) {
        if (ids == null) {
            return list();
        }
        if (ids.size() > 100 || ids.isEmpty() || new HashSet<>(ids).size() != ids.size()
                || ids.stream().anyMatch(id -> !id.matches(TaskCommands.ID))) {
            throw ApiProblem.invalid("ids", "Select between 1 and 100 distinct task identifiers.");
        }
        var selected = tasks.findAllById(ids);
        if (selected.size() != ids.size()) {
            throw ApiProblem.missing("A selected task");
        }
        Map<String, Task> byId = selected.stream().collect(Collectors.toMap(Task::id, task -> task));
        return ids.stream().map(id -> byId.get(id).view()).toList();
    }

    private Task lockTask(String id) {
        return tasks.lockById(id).orElseThrow(() -> ApiProblem.missing("Task"));
    }

    private List<Task> lockTasks(List<String> ids) {
        if (new HashSet<>(ids).size() != ids.size()) {
            throw ApiProblem.invalid("ids", "Select each task once.");
        }
        var rows = tasks.lockAllById(ids);
        if (rows.size() != ids.size()) {
            throw ApiProblem.missing("A selected task");
        }
        return rows;
    }

    private void lockIds() {
        jdbc.sql("SELECT pg_advisory_xact_lock(941802)").query((row, n) -> true).single();
    }

    private String nextId(Set<String> reserved) {
        String id;
        do {
            id = "TASK-" + jdbc.sql("SELECT nextval('task_number')").query(Long.class).single();
        } while (reserved.contains(id) || tasks.existsById(id));
        return id;
    }

    private static void validateTitle(String title) {
        if (title.isBlank() || title.indexOf(0) >= 0) {
            throw ApiProblem.invalid("title", "Enter a task title.");
        }
    }
}
