package com.mcavus.payment_service.application.service;

import com.mcavus.payment_service.application.port.in.DeadLetterAdminUseCase;
import com.mcavus.payment_service.application.port.out.DeadLetterRepositoryPort;
import com.mcavus.payment_service.application.port.out.KafkaReplayPort;
import com.mcavus.payment_service.application.port.out.TransactionPort;
import com.mcavus.payment_service.domain.DeadLetterMessage;
import com.mcavus.payment_service.domain.PaymentRuleViolationException;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

public class DeadLetterAdminService implements DeadLetterAdminUseCase {

    private final DeadLetterRepositoryPort deadLetterRepository;
    private final KafkaReplayPort kafkaReplayPort;
    private final TransactionPort transactionPort;

    public DeadLetterAdminService(
            DeadLetterRepositoryPort deadLetterRepository,
            KafkaReplayPort kafkaReplayPort,
            TransactionPort transactionPort) {
        this.deadLetterRepository = deadLetterRepository;
        this.kafkaReplayPort = kafkaReplayPort;
        this.transactionPort = transactionPort;
    }

    @Override
    public List<DeadLetterMessage> listPending() {
        return deadLetterRepository.findByStatus(DeadLetterMessage.Status.PENDING);
    }

    @Override
    public DeadLetterMessage replay(UUID messageId) {
        DeadLetterMessage message = deadLetterRepository.findById(messageId)
                .orElseThrow(() -> new NoSuchElementException("Dead letter message not found: " + messageId));
        if (message.status() == DeadLetterMessage.Status.REPLAYED) {
            throw new PaymentRuleViolationException("Dead letter message already replayed: " + messageId);
        }
        kafkaReplayPort.replay(message);
        DeadLetterMessage replayed = new DeadLetterMessage(
                message.id(),
                message.sourceTopic(),
                message.dlqTopic(),
                message.messageKey(),
                message.eventType(),
                message.payload(),
                message.exceptionClass(),
                message.errorMessage(),
                DeadLetterMessage.Status.REPLAYED,
                message.receivedAt(),
                Instant.now());
        return transactionPort.execute(() -> deadLetterRepository.save(replayed));
    }
}
