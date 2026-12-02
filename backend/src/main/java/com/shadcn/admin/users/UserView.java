package com.shadcn.admin.users;

import java.time.Instant;
import java.util.UUID;

public record UserView(UUID id, String firstName, String lastName, String username, String email,
                       String phoneNumber, UserStatus status, Role role, Instant createdAt,
                       Instant updatedAt, boolean demo, boolean invitationEligible) {
    public static UserView from(User user) {
        return new UserView(user.id(), user.firstName(), user.lastName(), user.username(), user.email(),
                user.phoneNumber(), user.status(), user.role(), user.createdAt(), user.updatedAt(), user.isDemo(),
                !user.isDemo() && user.passwordHash() == null
                        && (user.status() == UserStatus.invited || user.status() == UserStatus.inactive));
    }
}
