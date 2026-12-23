package com.ticket.audit;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "admin_audit_logs", indexes = {
        @Index(name = "idx_audit_created", columnList = "created_at"),
        @Index(name = "idx_audit_actor", columnList = "actor_username, created_at"),
        @Index(name = "idx_audit_resource", columnList = "resource_type, resource_id, created_at"),
        @Index(name = "idx_audit_action", columnList = "action, created_at"),
        @Index(name = "idx_audit_scope_created", columnList = "actor_scope, created_at"),
        @Index(name = "idx_audit_user_scope_created", columnList = "actor_user_id, actor_scope, created_at")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminAuditLogJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_username", nullable = false, length = 100)
    private String actorUsername;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "actor_roles", nullable = false, length = 255)
    private String actorRoles;

    @Builder.Default
    @Column(name = "actor_scope", nullable = false, length = 20)
    private String actorScope = "ADMIN";

    @Column(nullable = false, length = 80)
    private String action;

    @Column(name = "resource_type", nullable = false, length = 50)
    private String resourceType;

    @Column(name = "resource_id", length = 100)
    private String resourceId;

    @Column(nullable = false, length = 20)
    private String outcome;

    @Column(name = "error_code", length = 80)
    private String errorCode;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(name = "request_uri", length = 255)
    private String requestUri;

    @Column(name = "http_method", length = 10)
    private String httpMethod;

    @Column(name = "summary_json", columnDefinition = "TEXT")
    private String summaryJson;

    @Column(name = "diff_json", columnDefinition = "TEXT")
    private String diffJson;

    @Column(name = "duration_ms", nullable = false)
    private Long durationMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
