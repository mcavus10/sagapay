package com.mcavus.wallet_service.messaging;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class WalletCommandConsumer {

    private final WalletCommandHandler handler;

    public WalletCommandConsumer(WalletCommandHandler handler) {
        this.handler = handler;
    }

    @KafkaListener(topics = "wallet.commands", groupId = "wallet-service")
    public void onMessage(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader("eventType");
        if (header == null) {
            throw new IllegalArgumentException("Missing eventType header on wallet command");
        }
        String eventType = new String(header.value(), StandardCharsets.UTF_8);
        handler.handle(eventType, record.value());
    }
}
