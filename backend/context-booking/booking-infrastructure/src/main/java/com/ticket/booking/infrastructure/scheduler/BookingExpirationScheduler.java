package com.ticket.booking.infrastructure.scheduler;

import com.ticket.booking.application.usecase.ExpireHeldBookingsUseCase;
import com.ticket.shared.annotation.DistributedScheduledLock;
import com.ticket.shared.annotation.MonitorPerformance;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookingExpirationScheduler {

    private static final int EXPIRATION_BATCH_SIZE = 100;
    private static final int MAX_BATCHES_PER_CYCLE = 5;

    private final ExpireHeldBookingsUseCase expireHeldBookingsUseCase;

    @Scheduled(fixedDelayString = "${app.booking.scheduler.delay-ms:30000}")
    @MonitorPerformance(metricName = "velobus.scheduler.booking_expiration", slowThresholdMs = 1500)
    @DistributedScheduledLock(key = "booking-expiration", leaseSeconds = 25, minHoldSeconds = 5)
    public void scanAndExpireBookings() {
        try {
            int totalExpired = 0;
            for (int batch = 0; batch < MAX_BATCHES_PER_CYCLE; batch++) {
                int expiredCount = expireHeldBookingsUseCase.execute(LocalDateTime.now());
                totalExpired += expiredCount;
                if (expiredCount < EXPIRATION_BATCH_SIZE) {
                    break;
                }
            }
            if (totalExpired > 0) {
                log.info("[BOOKING SCHEDULER] Expired {} held booking(s) and released seat locks", totalExpired);
            }
        } catch (Exception e) {
            log.error("[BOOKING SCHEDULER] Error during scan and expire: {}", e.getMessage(), e);
        }
    }
}
