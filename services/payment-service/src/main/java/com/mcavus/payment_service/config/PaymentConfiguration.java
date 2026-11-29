package com.mcavus.payment_service.config;

import com.mcavus.payment_service.adapter.out.psp.PspProperties;
import com.mcavus.payment_service.application.port.out.DeadLetterRepositoryPort;
import com.mcavus.payment_service.application.port.out.InboxPort;
import com.mcavus.payment_service.application.port.out.KafkaReplayPort;
import com.mcavus.payment_service.application.port.out.OutboxPort;
import com.mcavus.payment_service.application.port.out.PaymentOrderRepositoryPort;
import com.mcavus.payment_service.application.port.out.PspPort;
import com.mcavus.payment_service.application.port.out.SagaInstanceRepositoryPort;
import com.mcavus.payment_service.application.port.out.SagaOutboxFactoryPort;
import com.mcavus.payment_service.application.port.out.TransactionPort;
import com.mcavus.payment_service.application.service.DeadLetterAdminService;
import com.mcavus.payment_service.application.service.PaymentApplicationService;
import com.mcavus.payment_service.application.service.SagaOrchestratorService;
import com.mcavus.payment_service.application.service.SagaSettings;
import com.mcavus.payment_service.application.service.StuckSagaRecoveryService;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({PspProperties.class, SagaProperties.class})
public class PaymentConfiguration {

    @Bean
    public SagaSettings sagaSettings(SagaProperties properties) {
        return new SagaSettings(properties.stepTimeout(), properties.maxRetries());
    }

    @Bean
    public SagaOrchestratorService sagaOrchestratorService(
            SagaInstanceRepositoryPort sagaRepository,
            PaymentOrderRepositoryPort paymentOrderRepository,
            InboxPort inboxPort,
            OutboxPort outboxPort,
            SagaOutboxFactoryPort outboxFactory,
            PspPort pspPort,
            TransactionPort transactionPort,
            SagaSettings settings) {
        return new SagaOrchestratorService(
                sagaRepository, paymentOrderRepository, inboxPort, outboxPort,
                outboxFactory, pspPort, transactionPort, settings);
    }

    @Bean
    public PaymentApplicationService paymentApplicationService(
            PaymentOrderRepositoryPort paymentOrderRepository,
            SagaInstanceRepositoryPort sagaInstanceRepository,
            OutboxPort outboxPort,
            SagaOutboxFactoryPort outboxFactory,
            TransactionPort transactionPort,
            SagaOrchestratorService sagaOrchestratorService,
            SagaSettings settings) {
        return new PaymentApplicationService(
                paymentOrderRepository, sagaInstanceRepository, outboxPort, outboxFactory,
                transactionPort, sagaOrchestratorService, settings);
    }

    @Bean
    public StuckSagaRecoveryService stuckSagaRecoveryService(
            SagaInstanceRepositoryPort sagaRepository,
            PaymentOrderRepositoryPort paymentOrderRepository,
            OutboxPort outboxPort,
            SagaOutboxFactoryPort outboxFactory,
            PspPort pspPort,
            SagaOrchestratorService sagaOrchestratorService,
            TransactionPort transactionPort,
            SagaSettings settings) {
        return new StuckSagaRecoveryService(
                sagaRepository, paymentOrderRepository, outboxPort, outboxFactory,
                pspPort, sagaOrchestratorService, transactionPort, settings);
    }

    @Bean
    public DeadLetterAdminService deadLetterAdminService(
            DeadLetterRepositoryPort deadLetterRepository,
            KafkaReplayPort kafkaReplayPort,
            TransactionPort transactionPort) {
        return new DeadLetterAdminService(deadLetterRepository, kafkaReplayPort, transactionPort);
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, ex) -> new TopicPartition(record.topic() + ".dlq", record.partition()));
        return new DefaultErrorHandler(recoverer, new FixedBackOff(500L, 3L));
    }
}
