package com.ticket.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface SpringDataAdminAuditLogRepository extends JpaRepository<AdminAuditLogJpaEntity, Long> {
    List<AdminAuditLogJpaEntity> findByResourceTypeAndResourceIdOrderByCreatedAtDesc(String resourceType, String resourceId);
    List<AdminAuditLogJpaEntity> findByActionOrderByCreatedAtDesc(String action);

    @Query("""
            SELECT a FROM AdminAuditLogJpaEntity a
            WHERE (:actorScope IS NULL OR a.actorScope = :actorScope)
              AND (:actorUserId IS NULL OR a.actorUserId = :actorUserId)
              AND (:outcome IS NULL OR a.outcome = :outcome)
              AND (:action IS NULL OR a.action = :action)
              AND (:fromTime IS NULL OR a.createdAt >= :fromTime)
              AND (:toTime IS NULL OR a.createdAt <= :toTime)
              AND (:keyword IS NULL
                   OR LOWER(a.actorUsername) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(a.action) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(a.resourceType) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(COALESCE(a.resourceId, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(COALESCE(a.requestUri, '')) LIKE LOWER(CONCAT('%', :keyword, '%')))
            ORDER BY a.createdAt DESC, a.id DESC
            """)
    Page<AdminAuditLogJpaEntity> searchLogs(
            @Param("actorScope") String actorScope,
            @Param("actorUserId") Long actorUserId,
            @Param("outcome") String outcome,
            @Param("action") String action,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("keyword") String keyword,
            Pageable pageable
    );

    @Modifying
    @Query("DELETE FROM AdminAuditLogJpaEntity a WHERE a.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
