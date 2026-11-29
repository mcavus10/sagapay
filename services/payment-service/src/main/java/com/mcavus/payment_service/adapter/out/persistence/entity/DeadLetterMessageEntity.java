package com.mcavus.payment_service.adapter.out.persistence.entity;

import com.mcavus.payment_service.domain.DeadLetterMessage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dead_letter_message")
public class DeadLetterMessageEntity {

    @Id
    private UUID id;

    @Column(name = "source_topic", nullable = false, updatable = false, length = 128)
    private String sourceTopic;

    @Column(name = "dlq_topic", nullable = false, updatable = false, length = 128)
    private String dlqTopic;

    @Column(name = "message_key", updatable = false, length = 128)
    private String messageKey;

    @Column(name = "event_type", updatable = false, length = 128)
    private String eventType;

    @Column(nullable = false, updatable = false)
    private String payload;

    @Column(name = "exception_class", updatable = false, length = 255)
    private String exceptionClass;

    @Column(name = "error_message", updatable = false)
    private String errorMessage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DeadLetterMessage.Status status;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "replayed_at")
    private Instant replayedAt;

    public DeadLetterMessageEntity() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getSourceTopic() {
        return sourceTopic;
    }

    public void setSourceTopic(String sourceTopic) {
        this.sourceTopic = sourceTopic;
    }

    public String getDlqTopic() {
        return dlqTopic;
    }

    public void setDlqTopic(String dlqTopic) {
        this.dlqTopic = dlqTopic;
    }

    public String getMessageKey() {
        return messageKey;
    }

    public void setMessageKey(String messageKey) {
        this.messageKey = messageKey;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public String getExceptionClass() {
        return exceptionClass;
    }

    public void setExceptionClass(String exceptionClass) {
        this.exceptionClass = exceptionClass;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public DeadLetterMessage.Status getStatus() {
        return status;
    }

    public void setStatus(DeadLetterMessage.Status status) {
        this.status = status;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public Instant getReplayedAt() {
        return replayedAt;
    }

    public void setReplayedAt(Instant replayedAt) {
        this.replayedAt = replayedAt;
    }
}
