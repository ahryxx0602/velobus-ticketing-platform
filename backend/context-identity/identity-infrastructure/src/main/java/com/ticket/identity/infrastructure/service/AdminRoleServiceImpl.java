package com.ticket.identity.infrastructure.service;

import com.ticket.identity.application.dto.PermissionModuleCatalogDto;
import com.ticket.identity.application.dto.SystemRoleRequest;
import com.ticket.identity.application.dto.SystemRoleResponse;
import com.ticket.identity.application.usecase.AdminRoleManagementUseCase;
import com.ticket.identity.domain.model.AdminPermissionCatalog;
import com.ticket.identity.domain.model.SystemRole;
import com.ticket.identity.domain.model.User;
import com.ticket.identity.domain.repository.SystemRoleRepository;
import com.ticket.identity.domain.repository.UserRepository;
import com.ticket.identity.infrastructure.persistence.entity.SystemRoleJpaEntity;
import com.ticket.identity.infrastructure.persistence.repository.SpringDataSystemRoleRepository;
import com.ticket.shared.dto.BulkActionResult;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.exception.EntityNotFoundException;
import com.ticket.shared.exception.ForbiddenException;
import com.ticket.shared.security.SuperAdminGuard;
import com.ticket.shared.tx.IsolatedTxHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminRoleServiceImpl implements AdminRoleManagementUseCase {

    private final SystemRoleRepository systemRoleRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private SpringDataSystemRoleRepository springRoleRepository;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    @Override
    @Transactional(readOnly = true)
    public List<PermissionModuleCatalogDto> getPermissionCatalog() {
        return AdminPermissionCatalog.MODULES.stream()
                .map(mod -> PermissionModuleCatalogDto.builder()
                        .moduleCode(mod.moduleCode())
                        .moduleName(mod.moduleName())
                        .routePath(mod.routePath())
                        .viewPermissionCode(mod.viewPermissionCode())
                        .permissions(mod.permissions().stream()
                                .map(p -> PermissionModuleCatalogDto.PermissionItemDto.builder()
                                        .code(p.code())
                                        .name(p.name())
                                        .httpMethod(p.httpMethod())
                                        .apiPattern(p.apiPattern())
                                        .description(p.description())
                                        .viewPermission(p.viewPermission())
                                        .build())
                                .toList())
                        .build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SystemRoleResponse> getAllRoles() {
        List<SystemRole> roles = systemRoleRepository.findAll();
        if (roles.isEmpty()) {
            return List.of();
        }
        // BE-MED-02: Single GROUP BY query to avoid N+1 userRepository.countByRoleCode calls per role
        Map<String, Long> userCountsByRole = userRepository.countUsersGroupedByRoleCode();
        return roles.stream()
                .map(role -> {
                    String normalizedCode = role.getCode() != null ? role.getCode().trim().toUpperCase() : "";
                    long count = userCountsByRole != null ? userCountsByRole.getOrDefault(normalizedCode, 0L) : 0L;
                    return toResponse(role, count);
                })
                .toList();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_CREATE", resourceType = "ROLE", resourceIdSpel = "#result?.code")
    public SystemRoleResponse createRole(SystemRoleRequest request, String currentAdminUsername) {
        String normalizedCode = SystemRole.normalizeCode(request.getCode());
        if (systemRoleRepository.existsByCode(normalizedCode)) {
            throw new BusinessException("ROLE_CODE_EXISTS", "Mã Role đã tồn tại trên hệ thống: " + normalizedCode);
        }

        SystemRole role = SystemRole.builder()
                .code(normalizedCode)
                .name(request.getName())
                .description(request.getDescription())
                .category(request.getCategory() != null && !request.getCategory().isBlank() ? request.getCategory() : "SYSTEM")
                .permissions(request.getPermissions())
                .systemDefault(false)
                .build();
        role.validateAndNormalize();

        // BE-SEC-002: Chống leo thang đặc quyền — Custom Admin không được tạo Role chứa quyền mà chính họ không có
        enforcePermissionSubsetForCaller(role.getPermissions(), currentAdminUsername);

        SystemRole saved = systemRoleRepository.save(role);
        com.ticket.shared.audit.AuditDiffContext.record(
                java.util.Map.of(),
                java.util.Map.of("code", saved.getCode(), "name", saved.getName(), "permissions", saved.getPermissions())
        );
        log.info("[ADMIN ROLE] Created custom role {} ({} permissions) by {}",
                saved.getCode(), saved.getPermissions().size(), currentAdminUsername);
        return toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_UPDATE", resourceType = "ROLE", resourceIdSpel = "#id")
    public SystemRoleResponse updateRole(Long id, SystemRoleRequest request, String currentAdminUsername) {
        SystemRole existing = systemRoleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("SystemRole", id));

        if (existing.isSystemDefault()) {
            throw new BusinessException("SYSTEM_ROLE_PROTECTED",
                    "Không thể chỉnh sửa 3 Role mặc định gốc của hệ thống (" + existing.getCode() + ")");
        }

        enforceCannotModifyOwnCustomRole(existing.getCode(), currentAdminUsername);
        // BE-SEC-002: Không được chỉnh sửa một Role đang có quyền cao hơn quyền hiện tại của caller
        enforcePermissionSubsetForCaller(existing.getPermissions(), currentAdminUsername);

        String prevName = existing.getName();
        java.util.List<String> prevPermissions = existing.getPermissions() != null
                ? new java.util.ArrayList<>(existing.getPermissions())
                : java.util.Collections.emptyList();

        existing.setName(request.getName());
        existing.setDescription(request.getDescription());
        if (request.getCategory() != null && !request.getCategory().isBlank()) {
            existing.setCategory(request.getCategory());
        }
        existing.setPermissions(request.getPermissions());
        existing.validateAndNormalize();

        // BE-SEC-002: Tập quyền mới gán vào Role cũng phải là tập con của quyền hiện tại của caller
        enforcePermissionSubsetForCaller(existing.getPermissions(), currentAdminUsername);

        SystemRole saved = systemRoleRepository.save(existing);
        com.ticket.shared.audit.AuditDiffContext.record(
                java.util.Map.of("name", String.valueOf(prevName), "permissions", prevPermissions),
                java.util.Map.of("name", saved.getName(), "permissions", saved.getPermissions())
        );
        log.info("[ADMIN ROLE] Updated custom role {} ({} permissions) by {}",
                saved.getCode(), saved.getPermissions().size(), currentAdminUsername);
        return toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_DELETE", resourceType = "ROLE", resourceIdSpel = "#id")
    public void deleteRole(Long id, String currentAdminUsername) {
        SystemRole existing = systemRoleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("SystemRole", id));

        if (existing.isSystemDefault()) {
            throw new BusinessException("SYSTEM_ROLE_PROTECTED",
                    "Không thể xóa 3 Role mặc định gốc của hệ thống (" + existing.getCode() + ")");
        }

        enforceCannotModifyOwnCustomRole(existing.getCode(), currentAdminUsername);
        enforcePermissionSubsetForCaller(existing.getPermissions(), currentAdminUsername);

        long assignedUsers = userRepository.countByRoleCode(existing.getCode());
        if (assignedUsers > 0) {
            throw new BusinessException("ROLE_IN_USE",
                    "Không thể xóa Role '" + existing.getCode() + "' vì đang có " + assignedUsers + " tài khoản được gán Role này. Vui lòng đổi Role cho các tài khoản đó trước.");
        }

        if (springRoleRepository != null) {
            SystemRoleJpaEntity entity = springRoleRepository.findByIdAndDeletedAtIsNull(id)
                    .orElseThrow(() -> new EntityNotFoundException("SystemRole", id));
            entity.setDeletedAt(LocalDateTime.now());
            if (currentAdminUsername != null && !currentAdminUsername.isBlank()) {
                userRepository.findByUsername(currentAdminUsername).ifPresent(u -> entity.setDeletedBy(u.getId()));
            }
            springRoleRepository.save(entity);
            log.info("[ADMIN ROLE] Soft-deleted custom role {} by {}", existing.getCode(), currentAdminUsername);
            return;
        }
        systemRoleRepository.deleteById(existing.getId());
        log.info("[ADMIN ROLE] Deleted custom role {} by {}", existing.getCode(), currentAdminUsername);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SystemRoleResponse> getTrashedRoles() {
        if (springRoleRepository == null) return List.of();
        return springRoleRepository.findAllByDeletedAtIsNotNullOrderByDeletedAtDesc().stream()
                .map(r -> SystemRoleResponse.builder()
                        .id(r.getId()).code(r.getCode()).name(r.getName())
                        .description(r.getDescription()).category(r.getCategory())
                        .systemDefault(r.isSystemDefault())
                        .permissions(r.getPermissionsText() == null || r.getPermissionsText().isBlank()
                                ? List.of() : Arrays.stream(r.getPermissionsText().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList())
                        .build())
                .toList();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_RESTORE", resourceType = "ROLE", resourceIdSpel = "#id")
    public void restoreRole(Long id, String currentAdminUsername) {
        if (springRoleRepository == null) throw new EntityNotFoundException("SystemRole", id);
        SystemRoleJpaEntity entity = springRoleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("SystemRole", id));
        if (entity.getDeletedAt() == null) return;
        List<String> perms = entity.getPermissionsText() == null || entity.getPermissionsText().isBlank()
                ? List.of()
                : Arrays.stream(entity.getPermissionsText().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        enforceCannotModifyOwnCustomRole(entity.getCode(), currentAdminUsername);
        enforcePermissionSubsetForCaller(perms, currentAdminUsername);
        if (systemRoleRepository.existsByCode(entity.getCode())) {
            throw new BusinessException("ROLE_CODE_EXISTS", "Mã vai trò '" + entity.getCode() + "' đã tồn tại.");
        }
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        springRoleRepository.save(entity);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_HARD_DELETE", resourceType = "ROLE", resourceIdSpel = "#id")
    public void hardDeleteRole(Long id, String currentAdminUsername) {
        SuperAdminGuard.requireSuperAdmin();
        if (springRoleRepository == null) throw new EntityNotFoundException("SystemRole", id);
        SystemRoleJpaEntity entity = springRoleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("SystemRole", id));
        if (entity.getDeletedAt() == null) {
            throw new BusinessException("SOFT_DELETE_REQUIRED", "Phải xóa mềm vai trò vào Thùng rác trước khi xóa vĩnh viễn.");
        }
        if (entity.isSystemDefault()) {
            throw new BusinessException("SYSTEM_ROLE_PROTECTED", "Không thể xóa 3 Role mặc định gốc của hệ thống");
        }
        long assignedUsers = userRepository.countByRoleCode(entity.getCode());
        if (assignedUsers > 0) {
            throw new BusinessException("ROLE_IN_USE", "Không thể xóa vĩnh viễn Role vì còn " + assignedUsers + " tài khoản đang dùng.");
        }
        springRoleRepository.delete(entity);
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_BULK_SOFT_DELETE", resourceType = "ROLE")
    public BulkActionResult bulkSoftDeleteRoles(List<Long> ids, String currentAdminUsername) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> deleteRole(id, currentAdminUsername));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_BULK_RESTORE", resourceType = "ROLE")
    public BulkActionResult bulkRestoreRoles(List<Long> ids, String currentAdminUsername) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> restoreRole(id, currentAdminUsername));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "ROLE_BULK_HARD_DELETE", resourceType = "ROLE")
    public BulkActionResult bulkHardDeleteRoles(List<Long> ids, String currentAdminUsername) {
        SuperAdminGuard.requireSuperAdmin();
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> hardDeleteRole(id, currentAdminUsername));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    /**
     * PC-02: Nhân sự mang Custom Role không được phép tự sửa hoặc xóa chính Role mình đang mang
     */
    private void enforceCannotModifyOwnCustomRole(String targetRoleCode, String currentAdminUsername) {
        if (currentAdminUsername == null || currentAdminUsername.isBlank()) {
            return;
        }
        Optional<User> callerOpt = userRepository.findByUsername(currentAdminUsername);
        if (callerOpt.isPresent()) {
            User caller = callerOpt.get();
            if (!caller.isSuperAdmin() && targetRoleCode.equalsIgnoreCase(caller.getEffectiveRoleCode())) {
                throw new ForbiddenException("CANNOT_MODIFY_OWN_ROLE",
                        "Bạn không được phép tự chỉnh sửa quyền hạn hoặc xóa chính Role mà tài khoản của bạn đang sử dụng");
            }
        }
    }

    /**
     * BE-SEC-002: Nhân sự mang Custom Role chỉ được phép tạo/sửa/xóa các Role mà tập quyền là tập con (subset) của quyền họ đang sở hữu.
     */
    private void enforcePermissionSubsetForCaller(List<String> targetPermissions, String currentAdminUsername) {
        if (targetPermissions == null || targetPermissions.isEmpty()) {
            return;
        }
        java.util.Set<String> callerPermissions = resolveCallerPermissionsIfCustomAdmin(currentAdminUsername);
        if (callerPermissions == null) {
            return; // Super Admin -> toàn quyền
        }
        for (String perm : targetPermissions) {
            if (perm != null && !callerPermissions.contains(perm.trim().toUpperCase())) {
                throw new ForbiddenException("PRIVILEGE_ESCALATION_DETECTED",
                        "Bạn không thể cấp phát hoặc thao tác trên vai trò chứa quyền '" + perm + "' vượt quá phạm vi quyền hiện tại của bạn");
            }
        }
    }

    private java.util.Set<String> resolveCallerPermissionsIfCustomAdmin(String currentAdminUsername) {
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty()) {
            boolean hasCustomRole = auth.getAuthorities().stream()
                    .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                    .anyMatch(a -> a != null && a.startsWith("CUSTOM_ROLE_"));
            if (hasCustomRole) {
                return auth.getAuthorities().stream()
                        .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                        .filter(a -> a != null && a.startsWith("PERM_"))
                        .map(a -> a.substring(5))
                        .collect(java.util.stream.Collectors.toSet());
            }
            boolean hasBaseAdmin = auth.getAuthorities().stream()
                    .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                    .anyMatch("ROLE_ADMIN"::equals);
            if (hasBaseAdmin) {
                return null;
            }
        }
        if (currentAdminUsername != null && !currentAdminUsername.isBlank()) {
            Optional<User> callerOpt = userRepository.findByUsername(currentAdminUsername);
            if (callerOpt.isPresent()) {
                if (callerOpt.get().isSuperAdmin()) {
                    return null;
                }
                String callerRoleCode = callerOpt.get().getEffectiveRoleCode();
                return systemRoleRepository.findByCode(callerRoleCode)
                        .map(sr -> new java.util.HashSet<>(sr.getPermissions()))
                        .orElseGet(java.util.HashSet::new);
            }
            if ("admin".equalsIgnoreCase(currentAdminUsername.trim())) {
                return null;
            }
        }
        return java.util.Collections.emptySet(); // Fail-Closed
    }

    private SystemRoleResponse toResponse(SystemRole role) {
        long userCount = userRepository.countByRoleCode(role.getCode());
        return toResponse(role, userCount);
    }

    private SystemRoleResponse toResponse(SystemRole role, long userCount) {
        return SystemRoleResponse.builder()
                .id(role.getId())
                .code(role.getCode())
                .name(role.getName())
                .description(role.getDescription())
                .category(role.getCategory())
                .permissions(role.getPermissions())
                .systemDefault(role.isSystemDefault())
                .userCount(userCount)
                .createdAt(role.getCreatedAt())
                .updatedAt(role.getUpdatedAt())
                .build();
    }
}
