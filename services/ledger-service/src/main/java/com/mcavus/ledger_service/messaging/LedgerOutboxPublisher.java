package com.mcavus.ledger_service.messaging;

import com.mcavus.ledger_service.model.OutboxEvent;
import com.mcavus.ledger_service.repository.OutboxEventRepository;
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
public class LedgerOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(LedgerOutboxPublisher.class);

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;

    public LedgerOutboxPublisher(
            OutboxEventRepository outboxEventRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            TransactionTemplate transactionTemplate) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    @Scheduled(fixedDelayString = "${sagapay.outbox.poll-interval-ms:500}")
    public void publishPending() {
        List<OutboxEvent> pending = outboxEventRepository.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc();
        for (OutboxEvent event : pending) {
            try {
                ProducerRecord<String, String> record = new ProducerRecord<>(
                        event.topic(), event.messageKey(), event.payload());
                record.headers().add("eventType", event.eventType().getBytes(StandardCharsets.UTF_8));
                kafkaTemplate.send(record).get(5, TimeUnit.SECONDS);
                markPublished(event.id());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                markFailed(event.id(), e.getMessage());
                break;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                log.warn("Failed to publish ledger outbox event {}: {}", event.id(), e.getMessage());
                markFailed(event.id(), e.getMessage());
            }
        }
    }

    private void markPublished(UUID id) {
        transactionTemplate.executeWithoutResult(status ->
                outboxEventRepository.findById(id).ifPresent(e -> e.markPublished(Instant.now())));
    }

    private void markFailed(UUID id, String error) {
        transactionTemplate.executeWithoutResult(status ->
                outboxEventRepository.findById(id).ifPresent(e -> e.markAttemptFailed(error)));
    }
}
