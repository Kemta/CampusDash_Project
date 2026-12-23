package com.example.order_service.service;

import com.example.order_service.client.Integrations;
import com.example.order_service.dto.Contracts.RefundResponse;
import com.example.order_service.model.Order;
import com.example.order_service.model.OutgoingMessage;
import com.example.order_service.repository.OrderRepository;
import com.example.order_service.repository.OutgoingMessageRepository;

import feign.FeignException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Sends the refunds (FR-23), delivery requests (FR-25) and notifications (FR-28) that were saved together with a
 * status change, after that change is committed.
 *
 * <p>The retries are bounded (NFR-03): a message is tried at most {@code campusdash.messages.max-attempts} times,
 * waiting longer each time. A message that is rejected or whose last attempt fails stays in the table with
 * {@code failed = true} and its last error, and is logged as an ERROR. It is not sent again by itself and never holds
 * up other messages. Sending twice is harmless: the receiving services recognise the order and answer the same.
 */
@Component
public class MessageSender {

    private static final Logger log =
            LoggerFactory.getLogger(MessageSender.class);

    // After this many failures in one scheduled run, a service's other messages wait for the next run.
    private static final int FAILURES_PER_RUN = 3;

    private final Integrations integrations;
    private final OutgoingMessageRepository messages;
    private final OrderRepository orders;
    private final int maxAttempts;
    private final Duration firstWait;
    private final Duration maxWait;

    public MessageSender(
            Integrations integrations,
            OutgoingMessageRepository messages,
            OrderRepository orders,
            @Value("${campusdash.messages.max-attempts:10}") int maxAttempts,
            @Value("${campusdash.messages.first-wait:5s}") Duration firstWait,
            @Value("${campusdash.messages.max-wait:5m}") Duration maxWait
    ) {
        if (maxAttempts < 1 || firstWait.isNegative()
                || maxWait.compareTo(firstWait) < 0) {
            throw new IllegalArgumentException(
                    "campusdash.messages needs max-attempts >= 1 "
                            + "and max-wait >= first-wait >= 0"
            );
        }
        this.integrations = integrations;
        this.messages = messages;
        this.orders = orders;
        this.maxAttempts = maxAttempts;
        this.firstWait = firstWait;
        this.maxWait = maxWait;
    }

    /** Sends the new messages of an order. Never fails: what cannot be sent now is tried again later. */
    public void sendNew(Long orderId) {

        send(messages.findByOrderIdAndAttemptsAndFailedFalseOrderByIdAsc(
                orderId, 0
        ), 1);
    }

    /** Someone repeated the request, so the messages that were given up get a new chance. */
    public void retryFailed(Long orderId) {

        messages.resetFailed(
                orderId, LocalDateTime.now().plusMinutes(1)
        );

        sendNew(orderId);
    }

    @Scheduled(
            initialDelayString = "${campusdash.messages.check-interval:5s}",
            fixedDelayString = "${campusdash.messages.check-interval:5s}"
    )
    public void sendDue() {

        send(messages.findTop100ByFailedFalseAndNextAttemptLessThanEqualOrderByIdAsc(
                LocalDateTime.now()
        ), FAILURES_PER_RUN);
    }

    private void send(List<OutgoingMessage> toSend, int allowedFailures) {

        int paymentFailures = 0;
        int deliveryFailures = 0;

        for (OutgoingMessage message : toSend) {

            boolean refund =
                    message.type == OutgoingMessage.Type.REFUND;

            // Do not wait for a service that does not answer again and again.
            // The skipped messages keep their time and are first next time.
            if ((refund ? paymentFailures : deliveryFailures)
                    >= allowedFailures) {
                continue;
            }

            if (!trySend(message)) {
                if (refund) {
                    paymentFailures++;
                } else {
                    deliveryFailures++;
                }
            }
        }
    }

    private boolean trySend(OutgoingMessage message) {

        try {
            deliver(message);
        } catch (RuntimeException exception) {
            recordFailure(message, exception);
            return false;
        }

        messages.deleteAllByIdInBatch(List.of(message.id));

        if (message.attempts > 0) {
            log.info(
                    "{} of order {} ({}) sent on attempt {}",
                    message.type, message.orderId, message.status,
                    message.attempts + 1
            );
        }
        return true;
    }

    private void deliver(OutgoingMessage message) {

        Order order = orders.findById(message.orderId).orElseThrow();

        switch (message.type) {

            case REFUND -> {
                RefundResponse response = integrations.refund(order);

                if (response == null
                        || !"REFUNDED".equals(response.status())) {
                    throw new IllegalStateException(
                            "Refund was not confirmed: " + response
                    );
                }
            }

            case DELIVERY -> integrations.createDelivery(order);

            case NOTIFICATION ->
                    integrations.notifyStatus(order, message.status);
        }
    }

    private void recordFailure(
            OutgoingMessage message,
            RuntimeException exception
    ) {

        int attempts = message.attempts + 1;

        // Repeating a request that the other service rejected cannot succeed.
        boolean rejected =
                exception instanceof FeignException.FeignClientException;

        boolean failed = rejected || attempts >= maxAttempts;

        Duration wait = waitAfter(attempts);

        String error = exception.toString();

        messages.recordFailure(
                message.id,
                attempts,
                LocalDateTime.now().plus(wait),
                failed,
                error.substring(0, Math.min(error.length(), 500))
        );

        if (failed) {
            log.error(
                    "PERMANENTLY FAILED: {} of order {} ({}) after {} attempt(s), message {}",
                    message.type, message.orderId, message.status,
                    attempts, message.id, exception
            );
        } else {
            log.warn(
                    "{} of order {} ({}) not sent, attempt {}/{}, next in {} s: {}",
                    message.type, message.orderId, message.status,
                    attempts, maxAttempts, wait.toSeconds(), error
            );
        }
    }

    /** The first wait, doubled after every further attempt, up to the maximum. */
    Duration waitAfter(int attempts) {

        Duration wait = firstWait;

        for (int i = 1; i < attempts && wait.compareTo(maxWait) < 0; i++) {
            wait = wait.multipliedBy(2);
        }

        return wait.compareTo(maxWait) > 0 ? maxWait : wait;
    }
}
