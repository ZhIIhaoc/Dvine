package com.dvineservice.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Forwards BookingConfirmedEvent to Kafka once the surrounding database transaction has committed.
 * Publishing after commit means a booking whose update is rolled back never triggers an email.
 * Outside a transaction (fallbackExecution) the event is published straight away.
 */
@Component
@ConditionalOnProperty(name = "dvine.events.kafka.enabled", havingValue = "true")
public class KafkaBookingEventBridge {

    private static final Logger log = LoggerFactory.getLogger(KafkaBookingEventBridge.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String topic;

    public KafkaBookingEventBridge(KafkaTemplate<String, Object> kafkaTemplate,
                                   @Value("${dvine.events.kafka.booking-confirmed-topic:" + BookingEventTopics.BOOKING_CONFIRMED + "}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onBookingConfirmed(BookingConfirmedEvent event) {
        kafkaTemplate.send(topic, event.bookingReference(), event).whenComplete((result, error) -> {
            if (error != null) {
                // The booking itself is already confirmed; only the email notification is affected.
                log.error("Failed to publish BookingConfirmed for booking {}", event.bookingReference(), error);
            } else {
                log.info("Published BookingConfirmed for booking {} to {}-{}@{}", event.bookingReference(),
                        result.getRecordMetadata().topic(), result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset());
            }
        });
    }
}
