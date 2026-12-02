package com.shadcn.admin.tasks;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

final class TaskCommands {
    static final String ID = "TASK-[1-9][0-9]{0,9}";
    private static final String STATUS = "backlog|todo|in progress|done|canceled";
    private static final String LABEL = "bug|feature|documentation";
    private static final String PRIORITY = "low|medium|high|critical";
    private static final String CONTENT = "(?s).*\\S.*";

    private TaskCommands() {}

    record Write(@NotBlank @Size(max = 250) String title,
                 @NotNull @Pattern(regexp = STATUS, message = "Choose an allowed status.") String status,
                 @NotNull @Pattern(regexp = LABEL, message = "Choose an allowed label.") String label,
                 @NotNull @Pattern(regexp = PRIORITY, message = "Choose an allowed priority.") String priority) {}

    record Patch(@Size(max = 250) @Pattern(regexp = CONTENT, message = "Enter a title.") String title,
                 @Pattern(regexp = STATUS, message = "Choose an allowed status.") String status,
                 @Pattern(regexp = LABEL, message = "Choose an allowed label.") String label,
                 @Pattern(regexp = PRIORITY, message = "Choose an allowed priority.") String priority) {}

    record BulkUpdate(@NotNull @Size(min = 1, max = 100) List<@NotNull @Pattern(regexp = ID) String> ids,
                      @Pattern(regexp = STATUS, message = "Choose an allowed status.") String status,
                      @Pattern(regexp = LABEL, message = "Choose an allowed label.") String label,
                      @Pattern(regexp = PRIORITY, message = "Choose an allowed priority.") String priority) {}

    record BulkDelete(@NotNull @Size(min = 1, max = 100) List<@NotNull @Pattern(regexp = ID) String> ids) {}
}
