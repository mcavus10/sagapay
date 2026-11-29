package com.mcavus.payment_service.adapter.in.messaging;

import com.mcavus.payment_service.application.port.out.DeadLetterRepositoryPort;
import com.mcavus.payment_service.application.port.out.TransactionPort;
import com.mcavus.payment_service.domain.DeadLetterMessage;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Component
public class DlqKafkaConsumer {

    private final DeadLetterRepositoryPort deadLetterRepository;
    private final TransactionPort transactionPort;

    public DlqKafkaConsumer(DeadLetterRepositoryPort deadLetterRepository, TransactionPort transactionPort) {
        this.deadLetterRepository = deadLetterRepository;
        this.transactionPort = transactionPort;
    }

    @KafkaListener(
            topics = {"wallet.commands.dlq", "wallet.events.dlq", "ledger.commands.dlq", "ledger.events.dlq"},
            groupId = "payment-service-dlq")
    public void onDeadLetter(ConsumerRecord<String, String> record) {
        String sourceTopic = readHeader(record, KafkaHeaders.DLT_ORIGINAL_TOPIC);
        if (sourceTopic == null || sourceTopic.isBlank()) {
            sourceTopic = record.topic().replaceAll("\\.dlq$", "");
        }
        String eventType = readHeader(record, "eventType");
        String exceptionClass = readHeader(record, KafkaHeaders.DLT_EXCEPTION_FQCN);
        String errorMessage = readHeader(record, KafkaHeaders.DLT_EXCEPTION_MESSAGE);

        DeadLetterMessage message = new DeadLetterMessage(
                UUID.randomUUID(),
                sourceTopic,
                record.topic(),
                record.key(),
                eventType,
                record.value() != null ? record.value() : "",
                exceptionClass,
                errorMessage,
                DeadLetterMessage.Status.PENDING,
                Instant.now(),
                null);
        transactionPort.run(() -> deadLetterRepository.save(message));
    }

    private String readHeader(ConsumerRecord<String, String> record, String headerName) {
        Header header = record.headers().lastHeader(headerName);
        if (header == null || header.value() == null) {
            return null;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
