package com.shadcn.admin.users;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {
    @Query("select u from User u where lower(u.email) = lower(:email) and u.deletedAt is null")
    Optional<User> findEmail(String email);

    @Query("select u.id from User u where lower(u.email) = lower(:email) and u.deletedAt is null")
    Optional<UUID> findEmailId(String email);

    @Query("select u from User u where u.deletedAt is null order by u.username, u.id")
    List<User> directory(Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id and u.deletedAt is null")
    Optional<User> lockUser(UUID id);

    @Query("""
            select count(u) from User u where u.role = com.shadcn.admin.users.Role.superadmin
            and u.status = com.shadcn.admin.users.UserStatus.active and u.deletedAt is null
            and u.passwordHash is not null and not u.demo
            and (not u.verificationRequired or u.verifiedAt is not null)
            """)
    long activeAdministratorCount();

    @Query("select count(u) > 0 from User u where lower(u.username) = lower(:username) and u.id <> :except")
    boolean usernameInUse(String username, UUID except);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email) and u.id <> :except")
    boolean emailInUse(String email, UUID except);
}
