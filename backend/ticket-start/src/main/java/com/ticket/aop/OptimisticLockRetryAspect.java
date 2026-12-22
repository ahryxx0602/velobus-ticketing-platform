package com.ticket.aop;

import com.ticket.shared.annotation.RetryOnOptimisticLock;
import jakarta.persistence.OptimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Method;
import java.util.concurrent.ThreadLocalRandom;

/**
 * AOP Aspect tự động retry khi gặp xung đột Optimistic Locking (@Version).
 * Chạy BÊN NGOÀI @Transactional (@Order = HIGHEST_PRECEDENCE + 30) để mỗi lần retry
 * mở một transaction và Hibernate PersistenceContext sạch mới.
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class OptimisticLockRetryAspect {

    @Around("@annotation(retryAnnotation)")
    public Object retryOnOptimisticLock(ProceedingJoinPoint pjp, RetryOnOptimisticLock retryAnnotation) throws Throwable {
        if (TransactionSynchronizationManager.isActualTransactionActive() && !opensNewTransaction(pjp)) {
            log.warn("[OPTIMISTIC-RETRY] Bypassing retry for {} because an outer transaction is already active without REQUIRES_NEW",
                    pjp.getSignature().toShortString());
            return pjp.proceed();
        }

        int maxAttempts = Math.max(1, retryAnnotation.maxAttempts());
        long initialBackoffMs = Math.max(1L, retryAnnotation.initialBackoffMs());
        long maxBackoffMs = Math.max(initialBackoffMs, retryAnnotation.maxBackoffMs());

        int attempt = 0;
        while (true) {
            attempt++;
            try {
                return pjp.proceed();
            } catch (Throwable ex) {
                if (!isOptimisticLockConflict(ex) || attempt >= maxAttempts) {
                    throw ex;
                }
                long baseDelay = Math.min(maxBackoffMs, initialBackoffMs * (1L << Math.min(attempt - 1, 10)));
                long jitter = baseDelay > 4 ? ThreadLocalRandom.current().nextLong(0, baseDelay / 4 + 1) : 0L;
                long sleepMs = Math.min(maxBackoffMs, baseDelay + jitter);

                log.warn("[OPTIMISTIC-RETRY] Conflict on {} (attempt {}/{}). Retrying in {}ms...",
                        pjp.getSignature().toShortString(), attempt, maxAttempts, sleepMs);
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
    }

    private boolean opensNewTransaction(ProceedingJoinPoint pjp) {
        if (!(pjp.getSignature() instanceof MethodSignature methodSignature)) {
            return false;
        }
        Class<?> targetClass = pjp.getTarget() != null ? pjp.getTarget().getClass() : methodSignature.getDeclaringType();
        Method specificMethod = AopUtils.getMostSpecificMethod(methodSignature.getMethod(), targetClass);
        Transactional tx = AnnotatedElementUtils.findMergedAnnotation(specificMethod, Transactional.class);
        if (tx == null && targetClass != null) {
            tx = AnnotatedElementUtils.findMergedAnnotation(targetClass, Transactional.class);
        }
        return tx != null && tx.propagation() == Propagation.REQUIRES_NEW;
    }

    private boolean isOptimisticLockConflict(Throwable ex) {
        Throwable current = ex;
        int depth = 0;
        while (current != null && depth++ < 10) {
            if (current instanceof OptimisticLockingFailureException || current instanceof OptimisticLockException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
