package com.ticket.identity.presentation.controller;

import com.ticket.identity.application.dto.*;
import com.ticket.identity.application.usecase.*;
import com.ticket.identity.domain.model.UserStatus;
import com.ticket.shared.dto.ApiResponse;
import com.ticket.shared.dto.BulkActionResult;
import com.ticket.shared.dto.BulkIdsRequest;
import com.ticket.shared.dto.PageResponse;
import com.ticket.shared.security.SuperAdminGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminGetUsersUseCase getUsersUseCase;
    private final AdminGetUserDetailUseCase getUserDetailUseCase;
    private final AdminUpdateUserStatusUseCase updateUserStatusUseCase;
    private final AdminChangeUserRoleUseCase changeUserRoleUseCase;
    private final AdminResetPasswordUseCase resetPasswordUseCase;

    private AdminCreateUserUseCase createUserUseCase;
    private AdminUpdateUserUseCase updateUserUseCase;
    private AdminDeleteUserUseCase deleteUserUseCase;
    private AdminBulkUsersUseCase bulkUsersUseCase;

    @Autowired(required = false)
    public void setBulkUsersUseCase(AdminBulkUsersUseCase bulkUsersUseCase) {
        this.bulkUsersUseCase = bulkUsersUseCase;
    }

    @Autowired(required = false)
    public void setCreateUserUseCase(AdminCreateUserUseCase createUserUseCase) {
        this.createUserUseCase = createUserUseCase;
    }

    @Autowired(required = false)
    public void setUpdateUserUseCase(AdminUpdateUserUseCase updateUserUseCase) {
        this.updateUserUseCase = updateUserUseCase;
    }

    @Autowired(required = false)
    public void setDeleteUserUseCase(AdminDeleteUserUseCase deleteUserUseCase) {
        this.deleteUserUseCase = deleteUserUseCase;
    }

    @GetMapping
    public ApiResponse<PageResponse<UserDetailResponse>> getUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        PageResponse<UserDetailResponse> response = getUsersUseCase.execute(keyword, role, status, page, size);
        return ApiResponse.ok("Users retrieved successfully", response);
    }

    @GetMapping("/{id}")
    public ApiResponse<UserDetailResponse> getUserDetail(@PathVariable Long id) {
        UserDetailResponse response = getUserDetailUseCase.execute(id);
        return ApiResponse.ok("User details retrieved successfully", response);
    }

    @PostMapping
    public ResponseEntity<ApiResponse<UserDetailResponse>> createUser(
            @Valid @RequestBody AdminCreateUserRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        UserDetailResponse response = createUserUseCase.execute(request, adminUsername);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("User created successfully", response));
    }

    @PutMapping("/{id}")
    public ApiResponse<UserDetailResponse> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody AdminUpdateUserRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        UserDetailResponse response = updateUserUseCase.execute(id, request, adminUsername);
        return ApiResponse.ok("User updated successfully", response);
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteUser(
            @PathVariable Long id,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        deleteUserUseCase.execute(id, adminUsername);
        return ApiResponse.ok("User deleted successfully", null);
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<UserDetailResponse> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        UserDetailResponse response = updateUserStatusUseCase.execute(id, request, adminUsername);
        return ApiResponse.ok("User status updated successfully", response);
    }

    @PatchMapping("/{id}/role")
    public ApiResponse<UserDetailResponse> changeUserRole(
            @PathVariable Long id,
            @Valid @RequestBody ChangeUserRoleRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        UserDetailResponse response = changeUserRoleUseCase.execute(id, request, adminUsername);
        return ApiResponse.ok("User role updated successfully", response);
    }

    @PostMapping("/{id}/reset-password")
    public ApiResponse<Void> resetPassword(
            @PathVariable Long id,
            @Valid @RequestBody AdminResetPasswordRequest request,
            Principal principal) {
        if (principal != null && principal.getName() != null) {
            resetPasswordUseCase.execute(id, request, principal.getName());
        } else {
            resetPasswordUseCase.execute(id, request);
        }
        return ApiResponse.ok("User password reset successfully", null);
    }

    @GetMapping("/trash")
    public ApiResponse<List<UserDetailResponse>> getTrashedUsers() {
        return ApiResponse.ok("Trashed users retrieved successfully", bulkUsersUseCase.getTrashedUsers());
    }

    @PostMapping("/{id}/restore")
    public ApiResponse<Void> restoreUser(@PathVariable Long id, Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        bulkUsersUseCase.restoreUser(id, adminUsername);
        return ApiResponse.ok("User restored successfully", null);
    }

    @DeleteMapping("/{id}/hard")
    public ApiResponse<Void> hardDeleteUser(@PathVariable Long id, Principal principal) {
        SuperAdminGuard.requireSuperAdmin();
        String adminUsername = principal != null ? principal.getName() : "admin";
        bulkUsersUseCase.hardDeleteUser(id, adminUsername);
        return ApiResponse.ok("User permanently deleted", null);
    }

    @PostMapping("/bulk-status")
    public ApiResponse<BulkActionResult> bulkUpdateStatus(
            @Valid @RequestBody BulkUserStatusRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        return ApiResponse.ok("Bulk status update processed", bulkUsersUseCase.bulkUpdateUserStatus(request.getIds(), request.getStatus(), adminUsername));
    }

    @PostMapping("/bulk-role")
    public ApiResponse<BulkActionResult> bulkChangeRole(
            @Valid @RequestBody BulkUserRoleRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        return ApiResponse.ok("Bulk role update processed", bulkUsersUseCase.bulkChangeUserRole(request.getIds(), request.getRole(), adminUsername));
    }

    @PostMapping("/bulk-soft-delete")
    public ApiResponse<BulkActionResult> bulkSoftDeleteUsers(
            @Valid @RequestBody BulkIdsRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        return ApiResponse.ok("Bulk soft-delete users processed", bulkUsersUseCase.bulkSoftDeleteUsers(request.getIds(), adminUsername));
    }

    @PostMapping("/bulk-restore")
    public ApiResponse<BulkActionResult> bulkRestoreUsers(
            @Valid @RequestBody BulkIdsRequest request,
            Principal principal) {
        String adminUsername = principal != null ? principal.getName() : "admin";
        return ApiResponse.ok("Bulk restore users processed", bulkUsersUseCase.bulkRestoreUsers(request.getIds(), adminUsername));
    }

    @PostMapping("/bulk-hard-delete")
    public ApiResponse<BulkActionResult> bulkHardDeleteUsers(
            @Valid @RequestBody BulkIdsRequest request,
            Principal principal) {
        SuperAdminGuard.requireSuperAdmin();
        String adminUsername = principal != null ? principal.getName() : "admin";
        return ApiResponse.ok("Bulk hard-delete users processed", bulkUsersUseCase.bulkHardDeleteUsers(request.getIds(), adminUsername));
    }

    @Data
    public static class BulkUserStatusRequest {
        @NotEmpty
        @Size(max = 200, message = "Tối đa 200 tài khoản mỗi lần")
        private List<@NotNull Long> ids;
        @NotNull
        private UserStatus status;
    }

    @Data
    public static class BulkUserRoleRequest {
        @NotEmpty
        @Size(max = 200, message = "Tối đa 200 tài khoản mỗi lần")
        private List<@NotNull Long> ids;
        @NotBlank
        private String role;
    }
}
