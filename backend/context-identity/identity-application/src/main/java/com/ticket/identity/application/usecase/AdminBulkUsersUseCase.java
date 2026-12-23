package com.ticket.identity.application.usecase;

import com.ticket.identity.application.dto.UserDetailResponse;
import com.ticket.identity.domain.model.UserStatus;
import com.ticket.shared.dto.BulkActionResult;

import java.util.List;

public interface AdminBulkUsersUseCase {
    List<UserDetailResponse> getTrashedUsers();
    void restoreUser(Long id, String currentAdminUsername);
    void hardDeleteUser(Long id, String currentAdminUsername);
    BulkActionResult bulkUpdateUserStatus(List<Long> ids, UserStatus status, String currentAdminUsername);
    BulkActionResult bulkChangeUserRole(List<Long> ids, String roleCode, String currentAdminUsername);
    BulkActionResult bulkSoftDeleteUsers(List<Long> ids, String currentAdminUsername);
    BulkActionResult bulkRestoreUsers(List<Long> ids, String currentAdminUsername);
    BulkActionResult bulkHardDeleteUsers(List<Long> ids, String currentAdminUsername);
}
