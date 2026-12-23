package com.ticket.identity.application.usecase;

import com.ticket.identity.application.dto.PermissionModuleCatalogDto;
import com.ticket.identity.application.dto.SystemRoleRequest;
import com.ticket.identity.application.dto.SystemRoleResponse;
import com.ticket.shared.dto.BulkActionResult;

import java.util.List;

public interface AdminRoleManagementUseCase {
    List<PermissionModuleCatalogDto> getPermissionCatalog();
    List<SystemRoleResponse> getAllRoles();
    List<SystemRoleResponse> getTrashedRoles();
    SystemRoleResponse createRole(SystemRoleRequest request, String currentAdminUsername);
    SystemRoleResponse updateRole(Long id, SystemRoleRequest request, String currentAdminUsername);
    void deleteRole(Long id, String currentAdminUsername);
    void restoreRole(Long id, String currentAdminUsername);
    void hardDeleteRole(Long id, String currentAdminUsername);
    BulkActionResult bulkSoftDeleteRoles(List<Long> ids, String currentAdminUsername);
    BulkActionResult bulkRestoreRoles(List<Long> ids, String currentAdminUsername);
    BulkActionResult bulkHardDeleteRoles(List<Long> ids, String currentAdminUsername);
}
