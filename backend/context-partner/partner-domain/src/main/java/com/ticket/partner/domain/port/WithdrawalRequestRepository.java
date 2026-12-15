package com.ticket.partner.domain.port;

import com.ticket.partner.domain.model.WithdrawalRequest;
import com.ticket.partner.domain.model.WithdrawalStatus;

import java.util.List;
import java.util.Optional;

public interface WithdrawalRequestRepository {
    Optional<WithdrawalRequest> findById(Long id);
    default Optional<WithdrawalRequest> findByIdForUpdate(Long id) {
        return findById(id);
    }
    default Optional<WithdrawalRequest> findByOperatorIdAndIdempotencyKey(Long operatorId, String idempotencyKey) {
        return Optional.empty();
    }
    List<WithdrawalRequest> findByOperatorId(Long operatorId);
    List<WithdrawalRequest> findByStatus(WithdrawalStatus status);
    WithdrawalRequest save(WithdrawalRequest request);
}
