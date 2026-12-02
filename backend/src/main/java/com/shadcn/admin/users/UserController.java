package com.shadcn.admin.users;

import com.shadcn.admin.security.Identity;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasAnyRole('superadmin', 'admin')")
class UserController {
    private final UserService users;

    UserController(UserService users) {
        this.users = users;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('superadmin', 'admin', 'manager')")
    List<UserView> list() {
        return users.list();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('superadmin', 'admin', 'manager')")
    UserView get(@PathVariable UUID id) {
        return users.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    UserView create(@AuthenticationPrincipal Identity actor, @RequestBody @Valid UserCommands.Create command) {
        return users.create(actor, command);
    }

    @PatchMapping("/{id}")
    UserView update(@AuthenticationPrincipal Identity actor, @PathVariable UUID id,
                    @RequestBody @Valid UserCommands.Patch command) {
        return users.update(actor, id, command);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Identity actor, @PathVariable UUID id,
                @RequestBody @Valid UserCommands.Delete command) {
        users.delete(actor, id, command.confirmation());
    }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    UserView invite(@AuthenticationPrincipal Identity actor, @RequestBody @Valid UserCommands.Invite command) {
        return users.invite(actor, command);
    }

    @PostMapping("/bulk-status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(@AuthenticationPrincipal Identity actor, @RequestBody @Valid UserCommands.BulkStatus command) {
        users.bulkStatus(actor, command);
    }

    @PostMapping("/bulk-delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void bulkDelete(@AuthenticationPrincipal Identity actor, @RequestBody @Valid UserCommands.BulkDelete command) {
        users.bulkDelete(actor, command);
    }

    @PostMapping("/bulk-invite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void bulkInvite(@AuthenticationPrincipal Identity actor, @RequestBody @Valid UserCommands.BulkInvite command) {
        users.bulkInvite(actor, command);
    }
}
