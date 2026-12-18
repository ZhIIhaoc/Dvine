package com.dvineservice.event;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Topics and error handling for booking events.
 * A failing event is retried {@code retries} times, one second apart, then published to the dead-letter topic.
 * Messages that cannot even be deserialised skip the retries and go straight to the dead-letter topic.
 */
@Configuration
@ConditionalOnProperty(name = "dvine.events.kafka.enabled", havingValue = "true")
public class KafkaEventsConfig {

    @Bean
    public NewTopic bookingConfirmedTopic(
            @Value("${dvine.events.kafka.booking-confirmed-topic:" + BookingEventTopics.BOOKING_CONFIRMED + "}") String topic,
            @Value("${dvine.events.kafka.partitions:3}") int partitions) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(1).build();
    }

    @Bean
    public NewTopic bookingConfirmedDeadLetterTopic(
            @Value("${dvine.events.kafka.booking-confirmed-topic:" + BookingEventTopics.BOOKING_CONFIRMED + "}") String topic,
            @Value("${dvine.events.kafka.partitions:3}") int partitions) {
        return TopicBuilder.name(topic + ".DLT").partitions(partitions).replicas(1).build();
    }

    @Bean
    public CommonErrorHandler bookingEventErrorHandler(KafkaOperations<Object, Object> kafkaOperations,
                                                       @Value("${dvine.events.kafka.retries:2}") long retries) {
        // By default the recoverer publishes to "<topic>.DLT" on the same partition, which the DLT topic above provides.
        DefaultErrorHandler handler = new DefaultErrorHandler(
                new DeadLetterPublishingRecoverer(kafkaOperations), new FixedBackOff(1000L, retries));
        handler.addNotRetryableExceptions(DeserializationException.class);
        return handler;
    }
}
