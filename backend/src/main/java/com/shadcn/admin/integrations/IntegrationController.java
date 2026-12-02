package com.shadcn.admin.integrations;

import com.shadcn.admin.security.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/integrations")
@PreAuthorize("hasAnyRole('superadmin', 'admin')")
class IntegrationController {
    private final IntegrationService integrations;

    IntegrationController(IntegrationService integrations) {
        this.integrations = integrations;
    }

    @GetMapping
    List<IntegrationService.Integration> list(@AuthenticationPrincipal Identity actor) {
        return integrations.list(actor);
    }

    @PatchMapping("/{id}")
    IntegrationService.Integration update(@AuthenticationPrincipal Identity actor, @PathVariable String id,
                                          @RequestBody @Valid Configuration input) {
        return integrations.update(actor, id, input.enabled());
    }

    record Configuration(@NotNull Boolean enabled) {}
}
