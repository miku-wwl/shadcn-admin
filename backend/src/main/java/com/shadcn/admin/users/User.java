package com.shadcn.admin.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String firstName;
    private String lastName;
    private String username;
    private String email;
    private String phoneNumber;
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    private UserStatus status;
    @Enumerated(EnumType.STRING)
    private Role role;
    private Instant verifiedAt;
    private boolean verificationRequired;
    private Instant deletedAt;
    private long authVersion;
    private Instant createdAt;
    private Instant updatedAt;
    @Column(insertable = false, updatable = false)
    private boolean demo;

    protected User() {}

    public User(String firstName, String lastName, String username, String email, String phoneNumber,
                String passwordHash, UserStatus status, Role role, Instant now) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.username = username;
        this.email = email;
        this.phoneNumber = phoneNumber;
        this.passwordHash = passwordHash;
        this.status = status;
        this.role = role;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID id() { return id; }
    public String firstName() { return firstName; }
    public String lastName() { return lastName; }
    public String username() { return username; }
    public String email() { return email; }
    public String phoneNumber() { return phoneNumber; }
    public Role role() { return role; }
    public UserStatus status() { return status; }
    public String passwordHash() { return passwordHash; }
    public long authVersion() { return authVersion; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public boolean isVerified() { return verifiedAt != null; }
    public boolean isDeleted() { return deletedAt != null; }
    public boolean isDemo() { return demo; }

    public boolean canSignIn() {
        return !isDeleted() && !demo && status == UserStatus.active && passwordHash != null
                && !needsVerification();
    }

    public boolean needsVerification() {
        return verificationRequired && !isVerified();
    }

    public void requireVerification() {
        verificationRequired = true;
    }

    public void changeIdentity(String firstName, String lastName, String username, String email, String phone, Instant now) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.username = username;
        this.phoneNumber = phone;
        if (!Objects.equals(this.email, email)) {
            this.email = email;
            verifiedAt = null;
            authVersion++;
        }
        updatedAt = now;
    }

    public void changeUsername(String username, Instant now) {
        this.username = username;
        updatedAt = now;
    }

    public void changePassword(String hash, Instant now) {
        passwordHash = hash;
        authVersion++;
        updatedAt = now;
    }

    public void changeAccess(Role role, UserStatus status, Instant now) {
        if (role != this.role || status != this.status) {
            this.role = role;
            this.status = status;
            authVersion++;
            updatedAt = now;
        }
    }

    public void markVerified(Instant now) {
        verifiedAt = now;
        updatedAt = now;
    }

    public void erase(Instant now) {
        String key = id.toString().replace("-", "");
        firstName = "Deleted";
        lastName = "user";
        username = "deleted-" + key.substring(0, 22);
        email = key + "@deleted.invalid";
        phoneNumber = "";
        verifiedAt = null;
        deletedAt = now;
        changePassword(null, now);
        changeAccess(Role.cashier, UserStatus.inactive, now);
    }
}
