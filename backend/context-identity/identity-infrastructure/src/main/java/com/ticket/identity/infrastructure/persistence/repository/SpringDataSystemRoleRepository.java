package com.ticket.identity.infrastructure.persistence.repository;

import com.ticket.identity.infrastructure.persistence.entity.SystemRoleJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataSystemRoleRepository extends JpaRepository<SystemRoleJpaEntity, Long> {
    @Query("SELECT r FROM SystemRoleJpaEntity r WHERE r.code = :code AND r.deletedAt IS NULL")
    Optional<SystemRoleJpaEntity> findByCode(@Param("code") String code);

    @Query("SELECT COUNT(r) > 0 FROM SystemRoleJpaEntity r WHERE r.code = :code AND r.deletedAt IS NULL")
    boolean existsByCode(@Param("code") String code);

    @Query("SELECT r FROM SystemRoleJpaEntity r WHERE r.deletedAt IS NULL ORDER BY r.systemDefault DESC, r.id ASC")
    List<SystemRoleJpaEntity> findAllByOrderBySystemDefaultDescIdAsc();

    Optional<SystemRoleJpaEntity> findByIdAndDeletedAtIsNull(Long id);
    List<SystemRoleJpaEntity> findAllByDeletedAtIsNotNullOrderByDeletedAtDesc();
}
