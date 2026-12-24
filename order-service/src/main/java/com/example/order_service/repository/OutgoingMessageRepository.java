package com.example.order_service.repository;

import com.example.order_service.model.OutgoingMessage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** The updates are plain statements, so they do no harm when another instance has just deleted the message. */
public interface OutgoingMessageRepository
        extends JpaRepository<OutgoingMessage, Long> {

    /** The messages of an order that were not tried yet. */
    List<OutgoingMessage> findByOrderIdAndAttemptsAndFailedFalseOrderByIdAsc(
            Long orderId,
            int attempts
    );

    List<OutgoingMessage> findTop100ByFailedFalseAndNextAttemptLessThanEqualOrderByIdAsc(
            LocalDateTime now
    );

    /** The permanently failed messages. */
    List<OutgoingMessage> findByFailedTrueOrderByIdAsc();

    @Modifying
    @Transactional
    @Query("""
            update OutgoingMessage m
            set m.attempts = :attempts, m.nextAttempt = :nextAttempt, m.failed = :failed, m.lastError = :error
            where m.id = :id""")
    void recordFailure(
            @Param("id") Long id,
            @Param("attempts") int attempts,
            @Param("nextAttempt") LocalDateTime nextAttempt,
            @Param("failed") boolean failed,
            @Param("error") String error
    );

    @Modifying
    @Transactional
    @Query("""
            update OutgoingMessage m set m.attempts = 0, m.failed = false, m.nextAttempt = :nextAttempt
            where m.orderId = :orderId and m.failed = true""")
    void resetFailed(
            @Param("orderId") Long orderId,
            @Param("nextAttempt") LocalDateTime nextAttempt
    );
}
