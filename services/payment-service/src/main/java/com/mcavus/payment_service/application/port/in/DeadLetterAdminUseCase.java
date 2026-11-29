package com.mcavus.payment_service.application.port.in;

import com.mcavus.payment_service.domain.DeadLetterMessage;

import java.util.List;
import java.util.UUID;

public interface DeadLetterAdminUseCase {

    List<DeadLetterMessage> listPending();

    DeadLetterMessage replay(UUID messageId);
}
