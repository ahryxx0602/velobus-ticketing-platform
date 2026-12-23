package com.ticket.identity.infrastructure.persistence.repository;

import com.ticket.identity.domain.model.UserStatus;
import com.ticket.identity.infrastructure.persistence.entity.UserJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataUserRepository extends JpaRepository<UserJpaEntity, Long> {
    @Query("SELECT u FROM UserJpaEntity u WHERE u.username = :username AND u.deletedAt IS NULL")
    Optional<UserJpaEntity> findByUsername(@Param("username") String username);

    @Query("SELECT u FROM UserJpaEntity u WHERE u.email = :email AND u.deletedAt IS NULL")
    Optional<UserJpaEntity> findByEmail(@Param("email") String email);

    @Query("SELECT COUNT(u) > 0 FROM UserJpaEntity u WHERE u.username = :username AND u.deletedAt IS NULL")
    boolean existsByUsername(@Param("username") String username);

    @Query("SELECT COUNT(u) > 0 FROM UserJpaEntity u WHERE u.email = :email AND u.deletedAt IS NULL")
    boolean existsByEmail(@Param("email") String email);

    Optional<UserJpaEntity> findByIdAndDeletedAtIsNull(Long id);
    List<UserJpaEntity> findAllByDeletedAtIsNotNullOrderByDeletedAtDesc();

    @Query("SELECT u FROM UserJpaEntity u WHERE u.deletedAt IS NULL " +
           "AND (:keyword IS NULL OR :keyword = '' OR LOWER(u.username) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
           " OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
           " OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))) " +
           "AND (:role IS NULL OR :role = '' " +
           " OR (:role = 'CATEGORY_SYSTEM' AND u.role = 'ROLE_ADMIN') " +
           " OR (:role != 'CATEGORY_SYSTEM' AND (u.customRoleCode = :role OR (u.customRoleCode IS NULL AND u.role = :role)))) " +
           "AND (:status IS NULL OR u.status = :status)")
    Page<UserJpaEntity> searchUsers(@Param("keyword") String keyword,
                                    @Param("role") String role,
                                    @Param("status") UserStatus status,
                                    Pageable pageable);

    @Query("SELECT COUNT(u) FROM UserJpaEntity u WHERE u.deletedAt IS NULL AND (u.customRoleCode = :roleCode OR (u.customRoleCode IS NULL AND u.role = :roleCode))")
    long countByRoleCode(@Param("roleCode") String roleCode);

    @Query("SELECT COALESCE(u.customRoleCode, u.role), COUNT(u) FROM UserJpaEntity u WHERE u.deletedAt IS NULL GROUP BY COALESCE(u.customRoleCode, u.role)")
    List<Object[]> countUsersGroupedByRoleCode();
}
