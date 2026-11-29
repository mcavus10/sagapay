package com.mcavus.payment_service.application.port.in;

import java.util.UUID;

public interface HandleWalletReplyUseCase {

    void onHoldPlaced(UUID eventId, UUID sagaId, UUID holdId);

    void onHoldRejected(UUID eventId, UUID sagaId, String reason);

    void onHoldCaptured(UUID eventId, UUID sagaId);

    void onCaptureRejected(UUID eventId, UUID sagaId, String reason);

    void onHoldReleased(UUID eventId, UUID sagaId);

    void onHoldReleaseFailed(UUID eventId, UUID sagaId, String reason);

    void onWalletCaptureReversed(UUID eventId, UUID sagaId);

    void onWalletCaptureReversalFailed(UUID eventId, UUID sagaId, String reason);
}
