package com.shadcn.admin.auth;

import com.shadcn.admin.config.AdminProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
class TokenDigests {
    private static final String ALGORITHM = "HmacSHA256";
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    TokenDigests(AdminProperties properties) {
        String secret = properties.tokenSecret();
        if (secret == null || secret.length() < 32 || secret.isBlank()) {
            throw new IllegalStateException("Set APP_TOKEN_SECRET to a high-entropy value of at least 32 characters.");
        }
        key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    String code() {
        return String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
    }

    String token() {
        byte[] buffer = new byte[32];
        random.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    String protect(String scope, String value) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal((scope + ":" + value).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Token protection is unavailable.", error);
        }
    }

    boolean matches(String protectedValue, String scope, String supplied) {
        return MessageDigest.isEqual(protectedValue.getBytes(StandardCharsets.US_ASCII),
                protect(scope, supplied).getBytes(StandardCharsets.US_ASCII));
    }
}
