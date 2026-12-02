package com.shadcn.admin.settings;

import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import com.shadcn.admin.users.User;
import com.shadcn.admin.users.UserDirectory;
import java.net.URI;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.shadcn.admin.settings.SettingsModels.*;

@Service
class SettingsService {
    private final SettingsStore settings;
    private final UserDirectory users;
    private final Clock clock;

    SettingsService(SettingsStore settings, UserDirectory users, Clock clock) {
        this.settings = settings;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Profile profile(Identity actor) {
        var user = users.current(actor);
        return view(user, settings.read(user.id(), "profile", ProfilePreferences.class)
                .orElseGet(() -> new ProfilePreferences("", List.of())));
    }

    @Transactional
    public Profile profile(Identity actor, ProfileInput input) {
        var user = locked(actor);
        if (input.email() != null && (!user.isVerified() || !user.email().equalsIgnoreCase(input.email()))) {
            throw ApiProblem.invalid("email", "Choose the verified email address on your account.");
        }
        String username = input.username().strip();
        if (username.length() < 2 || username.codePoints().anyMatch(Character::isISOControl)) {
            throw ApiProblem.invalid("username", "Enter a username of at least two characters.");
        }
        var bio = input.bio() == null ? "" : input.bio().strip();
        if (!bio.isEmpty() && bio.length() < 4) {
            throw ApiProblem.invalid("bio", "Enter at least four characters or leave the bio empty.");
        }
        var links = input.urls() == null ? List.<Link>of() : input.urls();
        for (int index = 0; index < links.size(); index++) {
            if (!isWebUrl(links.get(index).value())) {
                throw ApiProblem.invalid("urls." + index + ".value", "Use an HTTP or HTTPS URL.");
            }
        }
        users.checkUnique(username, user.email(), user.id());
        if (!username.equals(user.username())) {
            user.changeUsername(username, clock.instant());
        }
        var preferences = new ProfilePreferences(bio, links);
        settings.write(user.id(), "profile", preferences);
        return view(user, preferences);
    }

    @Transactional(readOnly = true)
    public Account account(Identity actor) {
        return settings.read(actor.id(), "account", Account.class).orElseGet(() -> {
            var user = users.current(actor);
            var fullName = user.firstName() + " " + user.lastName();
            var shortName = fullName.substring(0, Math.min(30, fullName.length())).stripTrailing();
            return new Account(shortName, null, "en");
        });
    }

    @Transactional
    public Account account(Identity actor, Account input) {
        var cleanName = input.name().strip();
        if (cleanName.length() < 2 || cleanName.codePoints().anyMatch(Character::isISOControl)) {
            throw ApiProblem.invalid("name", "Enter a display name of at least two characters.");
        }
        return save(actor, "account", new Account(cleanName, input.dob(), input.language()));
    }

    @Transactional(readOnly = true)
    public Appearance appearance(Identity actor) {
        return settings.read(actor.id(), "appearance", Appearance.class).orElseGet(() -> new Appearance(null, null));
    }

    @Transactional
    public Appearance appearance(Identity actor, Appearance input) {
        return save(actor, "appearance", input);
    }

    @Transactional(readOnly = true)
    public Notifications notifications(Identity actor) {
        return settings.read(actor.id(), "notifications", Notifications.class)
                .orElseGet(() -> new Notifications("all", false, false, true, false, true));
    }

    @Transactional
    public Notifications notifications(Identity actor, Notifications input) {
        return save(actor, "notifications", input);
    }

    @Transactional(readOnly = true)
    public Display display(Identity actor) {
        return settings.read(actor.id(), "display", Display.class).orElseGet(() -> new Display(List.of("recents", "home")));
    }

    @Transactional
    public Display display(Identity actor, Display input) {
        if (new HashSet<>(input.items()).size() != input.items().size()) {
            throw ApiProblem.invalid("items", "Each display item can appear once.");
        }
        return save(actor, "display", input);
    }

    private User locked(Identity actor) {
        var user = users.locked(actor.id());
        if (!actor.isCurrent(user)) {
            throw Identity.expired();
        }
        return user;
    }

    private <T> T save(Identity actor, String section, T input) {
        var user = locked(actor);
        settings.write(user.id(), section, input);
        return input;
    }

    private static Profile view(User user, ProfilePreferences preferences) {
        String verified = user.isVerified() ? user.email() : null;
        return new Profile(user.username(), verified, preferences.bio(), preferences.urls(),
                verified == null ? List.of() : List.of(verified));
    }

    private static boolean isWebUrl(String input) {
        try {
            var uri = URI.create(input);
            return uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }
}
