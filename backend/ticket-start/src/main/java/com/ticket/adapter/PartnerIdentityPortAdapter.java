package com.ticket.adapter;

import com.ticket.identity.domain.model.User;
import com.ticket.identity.domain.model.UserRole;
import com.ticket.identity.domain.model.UserStatus;
import com.ticket.identity.domain.repository.UserRepository;
import com.ticket.partner.domain.port.PartnerIdentityPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

@Component
public class PartnerIdentityPortAdapter implements PartnerIdentityPort {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Autowired
    public PartnerIdentityPortAdapter(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public PartnerIdentityPortAdapter(UserRepository userRepository) {
        this(userRepository, new BCryptPasswordEncoder());
    }

    @Override
    public Optional<Long> findUserIdByUsername(String username) {
        if (username == null || username.trim().isEmpty()) {
            return Optional.empty();
        }
        return userRepository.findByUsername(username).map(User::getId);
    }

    @Override
    public boolean existsUserById(Long userId) {
        if (userId == null) return false;
        return userRepository.findById(userId).isPresent();
    }

    @Override
    @Transactional
    public void grantOperatorRole(Long userId) {
        if (userId == null) return;
        userRepository.findById(userId).ifPresent(user -> {
            user.changeRole(UserRole.ROLE_OPERATOR);
            userRepository.save(user);
        });
    }

    @Override
    @Transactional
    public Long provisionOperatorUser(String taxCode, String contactEmail, String brandName, String contactPhone) {
        String sanitizedTax = (taxCode != null ? taxCode.replaceAll("[^a-zA-Z0-9]", "").toLowerCase() : "");
        if (sanitizedTax.isEmpty()) {
            sanitizedTax = randomHex(8);
        }
        if (sanitizedTax.length() > 36) {
            sanitizedTax = sanitizedTax.substring(0, 36);
        }

        String baseUsername = "op_" + sanitizedTax;
        String username = baseUsername;
        int attempt = 0;
        while (userRepository.existsByUsername(username)) {
            attempt++;
            username = baseUsername + "_" + randomHex(4);
            if (attempt > 10) {
                username = "op_" + randomHex(12);
            }
        }

        String resolvedEmail = (contactEmail != null && !contactEmail.isBlank()) ? contactEmail.trim() : null;
        if (resolvedEmail == null || userRepository.existsByEmail(resolvedEmail)) {
            resolvedEmail = username + "@operator.velobus.local";
        }

        String resolvedFullName = (brandName != null && !brandName.isBlank()) ? brandName.trim() : username;
        if (resolvedFullName.length() > 100) {
            resolvedFullName = resolvedFullName.substring(0, 100);
        }

        String resolvedPhone = (contactPhone != null && !contactPhone.isBlank()) ? contactPhone.trim() : null;
        if (resolvedPhone != null && resolvedPhone.length() > 20) {
            resolvedPhone = resolvedPhone.substring(0, 20);
        }

        byte[] randomBytes = new byte[24];
        SECURE_RANDOM.nextBytes(randomBytes);
        String temporaryPassword = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        User operatorUser = User.builder()
                .username(username)
                .email(resolvedEmail)
                .passwordHash(passwordEncoder.encode(temporaryPassword))
                .fullName(resolvedFullName)
                .phone(resolvedPhone)
                .role(UserRole.ROLE_OPERATOR)
                .customRoleCode(UserRole.ROLE_OPERATOR.name())
                .status(UserStatus.ACTIVE)
                .tokenVersion(0L)
                .build();

        User saved = userRepository.save(operatorUser);
        return saved.getId();
    }

    private static String randomHex(int length) {
        byte[] bytes = new byte[(length + 1) / 2];
        SECURE_RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.substring(0, length);
    }
}
