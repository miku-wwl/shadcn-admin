package com.shadcn.admin.config;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("admin")
public record AdminProperties(
        @NotNull URI publicUrl,
        String tokenSecret,
        String bootstrapEmail,
        String bootstrapPassword,
        boolean registrationEnabled,
        @NotBlank @Email String mailFrom) {

    public AdminProperties {
        if (publicUrl != null && (publicUrl.getHost() == null
                || !("http".equals(publicUrl.getScheme()) || "https".equals(publicUrl.getScheme()))
                || publicUrl.getUserInfo() != null || publicUrl.getQuery() != null
                || publicUrl.getFragment() != null
                || !(publicUrl.getPath().isEmpty() || "/".equals(publicUrl.getPath())))) {
            throw new IllegalArgumentException("APP_PUBLIC_URL must be an HTTP(S) origin.");
        }
    }

    public URI link(String path, String token) {
        return publicUrl.resolve(path + "#token=" + token);
    }
}
