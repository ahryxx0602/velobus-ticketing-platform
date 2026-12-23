package com.ticket.shared.security;

import com.ticket.shared.exception.ForbiddenException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Chốt chặn lớp 2 (Defense-in-Depth) cho các thao tác Hard Delete:
 * Chỉ Super Admin gốc (ROLE_ADMIN không mang CUSTOM_ROLE_*) mới được phép thực hiện.
 */
public final class SuperAdminGuard {

    private SuperAdminGuard() {}

    public static void requireSuperAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new ForbiddenException("SUPER_ADMIN_REQUIRED", "Yêu cầu xác thực Super Admin");
        }
        Set<String> authorities = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        boolean isAdmin = authorities.contains("ROLE_ADMIN");
        boolean isCustomAdmin = authorities.stream().anyMatch(a -> a.startsWith("CUSTOM_ROLE_"));
        if (!isAdmin || isCustomAdmin) {
            throw new ForbiddenException(
                    "SUPER_ADMIN_REQUIRED",
                    "Chỉ Super Admin gốc mới được phép thực hiện xóa vĩnh viễn (Hard Delete)"
            );
        }
    }
}
