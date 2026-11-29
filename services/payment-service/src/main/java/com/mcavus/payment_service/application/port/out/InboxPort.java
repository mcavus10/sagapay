package com.mcavus.payment_service.application.port.out;

import java.util.UUID;

public interface InboxPort {

    boolean markIfNew(UUID eventId, String eventType);
}
