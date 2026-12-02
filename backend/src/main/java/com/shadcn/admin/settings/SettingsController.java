package com.shadcn.admin.settings;

import com.shadcn.admin.security.Identity;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.shadcn.admin.settings.SettingsModels.*;

@RestController
@RequestMapping("/api/v1/settings")
class SettingsController {
    private final SettingsService settings;

    SettingsController(SettingsService settings) {
        this.settings = settings;
    }

    @GetMapping("/profile")
    Profile profile(@AuthenticationPrincipal Identity actor) {
        return settings.profile(actor);
    }

    @PutMapping("/profile")
    Profile profile(@AuthenticationPrincipal Identity actor, @RequestBody @Valid ProfileInput input) {
        return settings.profile(actor, input);
    }

    @GetMapping("/account")
    Account account(@AuthenticationPrincipal Identity actor) {
        return settings.account(actor);
    }

    @PutMapping("/account")
    Account account(@AuthenticationPrincipal Identity actor, @RequestBody @Valid Account input) {
        return settings.account(actor, input);
    }

    @GetMapping("/appearance")
    Appearance appearance(@AuthenticationPrincipal Identity actor) {
        return settings.appearance(actor);
    }

    @PutMapping("/appearance")
    Appearance appearance(@AuthenticationPrincipal Identity actor, @RequestBody @Valid Appearance input) {
        return settings.appearance(actor, input);
    }

    @GetMapping("/notifications")
    Notifications notifications(@AuthenticationPrincipal Identity actor) {
        return settings.notifications(actor);
    }

    @PutMapping("/notifications")
    Notifications notifications(@AuthenticationPrincipal Identity actor, @RequestBody @Valid Notifications input) {
        return settings.notifications(actor, input);
    }

    @GetMapping("/display")
    Display display(@AuthenticationPrincipal Identity actor) {
        return settings.display(actor);
    }

    @PutMapping("/display")
    Display display(@AuthenticationPrincipal Identity actor, @RequestBody @Valid Display input) {
        return settings.display(actor, input);
    }
}
