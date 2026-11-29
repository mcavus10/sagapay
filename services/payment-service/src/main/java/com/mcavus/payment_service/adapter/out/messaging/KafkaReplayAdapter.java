package com.mcavus.payment_service.adapter.out.messaging;

import com.mcavus.payment_service.application.port.out.KafkaReplayPort;
import com.mcavus.payment_service.domain.DeadLetterMessage;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class KafkaReplayAdapter implements KafkaReplayPort {

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaReplayAdapter(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void replay(DeadLetterMessage message) {
        ProducerRecord<String, String> record = new ProducerRecord<>(
                message.sourceTopic(),
                message.messageKey(),
                message.payload());
        if (message.eventType() != null && !message.eventType().isBlank()) {
            record.headers().add("eventType", message.eventType().getBytes(StandardCharsets.UTF_8));
        }
        try {
            kafkaTemplate.send(record).get(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while replaying dead letter message " + message.id(), e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Failed to replay dead letter message " + message.id(), e);
        }
    }
}
