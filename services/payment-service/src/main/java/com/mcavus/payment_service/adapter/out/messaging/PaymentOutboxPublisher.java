package com.mcavus.payment_service.adapter.out.messaging;

import com.mcavus.payment_service.adapter.out.persistence.entity.OutboxEventEntity;
import com.mcavus.payment_service.adapter.out.persistence.repository.OutboxEventJpaRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class PaymentOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(PaymentOutboxPublisher.class);

    private final OutboxEventJpaRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;

    public PaymentOutboxPublisher(
            OutboxEventJpaRepository outboxRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            TransactionTemplate transactionTemplate) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    @Scheduled(fixedDelayString = "${sagapay.outbox.poll-interval-ms:500}")
    public void publishPending() {
        List<OutboxEventEntity> pending = outboxRepository.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc();
        for (OutboxEventEntity event : pending) {
            try {
                ProducerRecord<String, String> record = new ProducerRecord<>(
                        event.getTopic(), event.getMessageKey(), event.getPayload());
                record.headers().add("eventType", event.getEventType().getBytes(StandardCharsets.UTF_8));
                kafkaTemplate.send(record).get(5, TimeUnit.SECONDS);
                markPublished(event.getId());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                markFailed(event.getId(), e.getMessage());
                break;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                log.warn("Failed to publish payment outbox event {}: {}", event.getId(), e.getMessage());
                markFailed(event.getId(), e.getMessage());
            }
        }
    }

    private void markPublished(UUID id) {
        transactionTemplate.executeWithoutResult(status -> outboxRepository.findById(id).ifPresent(entity -> {
            entity.setPublishedAt(Instant.now());
            entity.setLastError(null);
        }));
    }

    private void markFailed(UUID id, String error) {
        transactionTemplate.executeWithoutResult(status -> outboxRepository.findById(id).ifPresent(entity -> {
            entity.setAttempts(entity.getAttempts() + 1);
            entity.setLastError(error);
        }));
    }
}
