package com.mcavus.payment_service.application.port.in;

import java.util.UUID;

public interface HandleLedgerReplyUseCase {

    void onTopUpRecorded(UUID eventId, UUID sagaId, UUID entryId);

    void onTopUpRejected(UUID eventId, UUID sagaId, String reason);

    void onTopUpReversed(UUID eventId, UUID sagaId);

    void onReversalRejected(UUID eventId, UUID sagaId, String reason);
}
