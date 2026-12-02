package com.shadcn.admin.audit;

import com.shadcn.admin.common.ApiProblem;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit-logs")
@PreAuthorize("hasAnyRole('superadmin', 'admin')")
public class AuditController {
    private final AuditLog audit;

    public AuditController(AuditLog audit) {
        this.audit = audit;
    }

    @GetMapping
    List<AuditLog.Entry> list(@RequestParam(defaultValue = "9223372036854775807") long before,
                              @RequestParam(defaultValue = "50") int limit) {
        if (before < 1 || limit < 1 || limit > 200) {
            throw ApiProblem.invalid("limit", "Use a positive cursor and a limit between 1 and 200.");
        }
        return audit.list(before, limit);
    }
}
