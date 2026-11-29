package com.mcavus.payment_service.application.port.out;

import com.mcavus.payment_service.domain.DeadLetterMessage;

public interface KafkaReplayPort {

    void replay(DeadLetterMessage message);
}
