package com.ticket.audit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SpringDataAdminAuditLogRepository extends JpaRepository<AdminAuditLogJpaEntity, Long> {
    List<AdminAuditLogJpaEntity> findByResourceTypeAndResourceIdOrderByCreatedAtDesc(String resourceType, String resourceId);
    List<AdminAuditLogJpaEntity> findByActionOrderByCreatedAtDesc(String action);
}
