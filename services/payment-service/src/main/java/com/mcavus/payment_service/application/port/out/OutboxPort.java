package com.mcavus.payment_service.application.port.out;

import com.mcavus.payment_service.domain.OutboxMessage;

public interface OutboxPort {

    void enqueue(OutboxMessage message);
}
