package com.shadcn.admin.security;

import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.users.Role;
import com.shadcn.admin.users.User;
import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public record Identity(UUID id, long version, Role role) implements Principal, Serializable {
    public static Identity from(User user) {
        return new Identity(user.id(), user.authVersion(), user.role());
    }

    @Override
    public String getName() {
        return id.toString();
    }

    public boolean isCurrent(User user) {
        return user.canSignIn() && user.authVersion() == version && user.role() == role;
    }

    public static ApiProblem expired() {
        return new ApiProblem(HttpStatus.UNAUTHORIZED, "Sign in to continue.");
    }
}
