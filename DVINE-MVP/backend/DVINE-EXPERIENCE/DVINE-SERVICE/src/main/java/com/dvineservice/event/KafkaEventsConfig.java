package com.dvineservice.event;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.kafka.DefaultKafkaConsumerFactoryCustomizer;
import org.springframework.boot.autoconfigure.kafka.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.Map;

/**
 * Topics and error handling for booking events.
 * A failing event is retried {@code retries} times, one second apart, then published to the dead-letter topic.
 * Messages that cannot even be deserialised skip the retries and go straight to the dead-letter topic.
 *
 * Serialisation is set here in code rather than in application.yml, because the release JAR ships without
 * application.yml and operators supply their own: events must not break if that file omits these settings.
 */
@Configuration
@ConditionalOnProperty(name = "dvine.events.kafka.enabled", havingValue = "true")
public class KafkaEventsConfig {

    /** Booking reference as a string key, event as JSON; acks=all with idempotence so retries never duplicate a send. */
    @Bean
    public DefaultKafkaProducerFactoryCustomizer bookingEventProducerSettings() {
        return factory -> factory.updateConfigs(Map.of(
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class,
                ProducerConfig.ACKS_CONFIG, "all",
                ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true));
    }

    /** JSON events, trusted only from this package; a bad message becomes a DeserializationException instead of a crash loop. */
    @Bean
    public DefaultKafkaConsumerFactoryCustomizer bookingEventConsumerSettings() {
        return factory -> factory.updateConfigs(Map.of(
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class,
                ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class,
                JsonDeserializer.TRUSTED_PACKAGES, "com.dvineservice.event",
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"));
    }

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
        return TopicBuilder.name(topic + BookingEventTopics.DEAD_LETTER_SUFFIX).partitions(partitions).replicas(1).build();
    }

    @Bean
    public CommonErrorHandler bookingEventErrorHandler(KafkaOperations<Object, Object> kafkaOperations,
                                                       @Value("${dvine.events.kafka.retries:2}") long retries) {
        // Dead letters go to "<topic>-dlt" on the same partition. Set explicitly so it never depends on library defaults.
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaOperations,
                (record, exception) -> new TopicPartition(record.topic() + BookingEventTopics.DEAD_LETTER_SUFFIX, record.partition()));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, retries));
        handler.addNotRetryableExceptions(DeserializationException.class);
        return handler;
    }
}
