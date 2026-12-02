package com.shadcn.admin.tasks;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "tasks")
class Task {
    @Id
    private String id;
    private String title;
    private String status;
    private String label;
    private String priority;
    private Instant createdAt;
    private Instant updatedAt;
    @Column(insertable = false, updatable = false)
    private boolean demo;

    protected Task() {}

    Task(String id, TaskCommands.Write fields, Instant now) {
        this.id = id;
        this.title = fields.title().strip();
        this.status = fields.status();
        this.label = fields.label();
        this.priority = fields.priority();
        createdAt = now;
        updatedAt = now;
    }

    void update(TaskCommands.Patch fields, Instant now) {
        if (fields.title() != null) title = fields.title().strip();
        if (fields.status() != null) status = fields.status();
        if (fields.label() != null) label = fields.label();
        if (fields.priority() != null) priority = fields.priority();
        updatedAt = now;
    }

    void updateBulk(TaskCommands.BulkUpdate fields, Instant now) {
        update(new TaskCommands.Patch(null, fields.status(), fields.label(), fields.priority()), now);
    }

    TaskView view() {
        return new TaskView(id, title, status, label, priority, demo);
    }

    String id() {
        return id;
    }
}
