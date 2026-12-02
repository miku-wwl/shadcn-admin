package com.shadcn.admin.users;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

final class UserCommands {
    private UserCommands() {}

    record Create(@NotBlank @Size(max = 60) String firstName, @NotBlank @Size(max = 60) String lastName,
                  @NotBlank @Size(min = 2, max = 30) String username,
                  @NotBlank @Email @Size(max = 254) String email,
                  @NotNull @Pattern(regexp = "[+0-9(). x#-]{0,40}") String phoneNumber,
                  @NotBlank @Size(max = 72) String password, @NotNull Role role, UserStatus status) {}

    record Patch(@Size(max = 60) String firstName, @Size(max = 60) String lastName,
                 @Size(max = 30) String username, @Email @Size(max = 254) String email,
                 @Pattern(regexp = "[+0-9(). x#-]{0,40}") String phoneNumber, @Size(max = 72) String password,
                 Role role, UserStatus status) {}

    record Invite(@NotBlank @Email @Size(max = 254) String email, @NotNull Role role,
                  @Size(max = 1000) String message) {}

    record Delete(@NotBlank @Size(max = 30) String confirmation) {}
    record BulkStatus(@NotNull @Size(min = 1, max = 100) List<@NotNull UUID> ids, @NotNull UserStatus status) {}
    record BulkDelete(@NotNull @Size(min = 1, max = 100) List<@NotNull UUID> ids, @NotBlank String confirmation) {}
    record BulkInvite(@NotNull @Size(min = 1, max = 100) List<@NotNull UUID> ids, @Size(max = 1000) String message) {}
}
