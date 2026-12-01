package com.ticket.partner.infrastructure.persistence.adapter;

import com.ticket.partner.domain.model.WalletTransaction;
import com.ticket.partner.domain.model.WalletTransactionType;
import com.ticket.partner.domain.port.WalletTransactionRepository;
import com.ticket.partner.infrastructure.persistence.entity.WalletTransactionJpaEntity;
import com.ticket.partner.infrastructure.persistence.repository.SpringDataWalletTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class WalletTransactionRepositoryImpl implements WalletTransactionRepository {

    private final SpringDataWalletTransactionRepository repository;

    @Override
    public Optional<WalletTransaction> findById(Long id) {
        return repository.findById(id).map(PartnerEntityMapper::toDomain);
    }

    @Override
    public List<WalletTransaction> findByOperatorId(Long operatorId) {
        return repository.findByOperatorIdOrderByCreatedAtDesc(operatorId).stream()
                .map(PartnerEntityMapper::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    public List<WalletTransaction> findByWalletId(Long walletId) {
        return repository.findByWalletIdOrderByCreatedAtDesc(walletId).stream()
                .map(PartnerEntityMapper::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    public boolean existsByBookingIdAndTransactionType(Long bookingId, WalletTransactionType transactionType) {
        if (bookingId == null || transactionType == null) {
            return false;
        }
        return repository.existsByBookingIdAndTransactionType(bookingId, transactionType);
    }

    @Override
    public Optional<WalletTransaction> findByBookingIdAndTransactionType(Long bookingId, WalletTransactionType transactionType) {
        if (bookingId == null || transactionType == null) {
            return Optional.empty();
        }
        return repository.findFirstByBookingIdAndTransactionTypeOrderByCreatedAtDesc(bookingId, transactionType)
                .map(PartnerEntityMapper::toDomain);
    }

    @Override
    public List<WalletTransaction> findByTripIdAndTransactionTypeIn(Long tripId, Collection<WalletTransactionType> transactionTypes) {
        if (tripId == null || transactionTypes == null || transactionTypes.isEmpty()) {
            return Collections.emptyList();
        }
        return repository.findByTripIdAndTransactionTypeIn(tripId, transactionTypes).stream()
                .map(PartnerEntityMapper::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    public WalletTransaction save(WalletTransaction transaction) {
        WalletTransactionJpaEntity entity = PartnerEntityMapper.toEntity(transaction);
        WalletTransactionJpaEntity saved = repository.save(entity);
        return PartnerEntityMapper.toDomain(saved);
    }
}
