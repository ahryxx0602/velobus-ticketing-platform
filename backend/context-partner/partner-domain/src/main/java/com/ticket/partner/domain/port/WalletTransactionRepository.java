package com.ticket.partner.domain.port;

import com.ticket.partner.domain.model.WalletTransaction;
import com.ticket.partner.domain.model.WalletTransactionType;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public interface WalletTransactionRepository {
    Optional<WalletTransaction> findById(Long id);
    List<WalletTransaction> findByOperatorId(Long operatorId);
    List<WalletTransaction> findByWalletId(Long walletId);
    default boolean existsByBookingIdAndTransactionType(Long bookingId, WalletTransactionType transactionType) {
        return false;
    }
    default Optional<WalletTransaction> findByBookingIdAndTransactionType(Long bookingId, WalletTransactionType transactionType) {
        return Optional.empty();
    }
    default List<WalletTransaction> findByTripIdAndTransactionTypeIn(Long tripId, Collection<WalletTransactionType> transactionTypes) {
        return Collections.emptyList();
    }
    WalletTransaction save(WalletTransaction transaction);
}
