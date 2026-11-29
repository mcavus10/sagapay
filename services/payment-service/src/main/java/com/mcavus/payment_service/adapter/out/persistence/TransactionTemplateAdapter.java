package com.mcavus.payment_service.adapter.out.persistence;

import com.mcavus.payment_service.application.port.out.TransactionPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

@Component
public class TransactionTemplateAdapter implements TransactionPort {

    private final TransactionTemplate transactionTemplate;

    public TransactionTemplateAdapter(TransactionTemplate transactionTemplate) {
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public <T> T execute(Supplier<T> action) {
        return transactionTemplate.execute(status -> action.get());
    }
}
