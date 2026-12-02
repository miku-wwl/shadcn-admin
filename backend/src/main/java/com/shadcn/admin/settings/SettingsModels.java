package com.shadcn.admin.settings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

final class SettingsModels {
    private SettingsModels() {}

    record Link(@NotBlank @Size(max = 500) String value) {}

    record ProfileInput(@NotBlank @Size(min = 2, max = 30) String username, @Email @Size(max = 254) String email,
                        @Size(max = 160) String bio, @Size(max = 10) List<@NotNull @Valid Link> urls) {}

    record Profile(String username, String email, String bio, List<Link> urls, List<String> verifiedEmails) {}

    record ProfilePreferences(String bio, List<Link> urls) {}

    record Account(@NotBlank @Size(min = 2, max = 30) String name,
                   @NotNull @PastOrPresent LocalDate dob,
                   @NotNull @Pattern(regexp = "en|fr|de|es|pt|ru|ja|ko|zh") String language) {}

    record Appearance(@NotNull @Pattern(regexp = "light|dark") String theme,
                      @NotNull @Pattern(regexp = "inter|manrope|system") String font) {}

    record Notifications(@NotNull @Pattern(regexp = "all|mentions|none") String type,
                         Boolean mobile, Boolean communication_emails, Boolean social_emails,
                         Boolean marketing_emails, @NotNull @AssertTrue Boolean security_emails) {
        Notifications {
            mobile = Boolean.TRUE.equals(mobile);
            communication_emails = Boolean.TRUE.equals(communication_emails);
            social_emails = Boolean.TRUE.equals(social_emails);
            marketing_emails = Boolean.TRUE.equals(marketing_emails);
        }
    }

    record Display(@NotNull @Size(min = 1, max = 6)
                   List<@NotNull @Pattern(regexp = "recents|home|applications|desktop|downloads|documents") String> items) {}
}
