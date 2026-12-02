package com.shadcn.admin.security;

import com.shadcn.admin.common.ApiProblem;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class Passwords {
    public static final int MIN_LENGTH = 12;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
    private final String dummy = encoder.encode(java.util.UUID.randomUUID().toString());

    public String hash(String value) {
        if (!encodable(value) || value.codePointCount(0, value.length()) < MIN_LENGTH || value.isBlank()) {
            throw ApiProblem.invalid("password", "Use at least 12 characters and at most 72 UTF-8 bytes.");
        }
        return encoder.encode(value);
    }

    public boolean matches(String input, String hash) {
        boolean validInput = encodable(input);
        boolean verified = encoder.matches(validInput ? input : "invalid-password", hash == null ? dummy : hash);
        return hash != null && validInput && verified;
    }

    private static boolean encodable(String value) {
        return value != null && value.indexOf(0) < 0 && StandardCharsets.UTF_8.newEncoder().canEncode(value)
                && value.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
