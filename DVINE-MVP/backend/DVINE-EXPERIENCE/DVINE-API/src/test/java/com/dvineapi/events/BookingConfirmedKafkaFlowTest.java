package com.dvineapi.events;

import com.dvineservice.event.BookingConfirmationListener;
import com.dvineservice.event.BookingConfirmedEvent;
import com.dvineservice.event.BookingEventTopics;
import com.dvineservice.event.KafkaBookingEventBridge;
import com.dvineservice.event.KafkaEventsConfig;
import com.dvineservice.event.ProcessedEventStore;
import com.dvineservice.service.BookingConfirmationEmailService;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.event.TransactionalEventListenerFactory;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * End-to-end test of the booking event flow against a real (embedded) Kafka broker:
 * Spring event -> Kafka topic -> listener -> email, including duplicates, retries and the dead-letter topic.
 */
@SpringBootTest(
        classes = BookingConfirmedKafkaFlowTest.TestConfig.class,
        properties = {
                "dvine.events.kafka.enabled=true",
                "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
                "dvine.events.kafka.partitions=1",
                "dvine.events.kafka.notifications-group=kafka-flow-test",
                "logging.level.org.springframework.kafka.listener=DEBUG",
                "logging.level.org.springframework.kafka.core=DEBUG"
        })
@EmbeddedKafka(partitions = 1)
@DirtiesContext
class BookingConfirmedKafkaFlowTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @SpringBootConfiguration
    @ImportAutoConfiguration({KafkaAutoConfiguration.class, JacksonAutoConfiguration.class})
    @Import({KafkaEventsConfig.class, KafkaBookingEventBridge.class, BookingConfirmationListener.class})
    static class TestConfig {

        /** Lets @TransactionalEventListener work in this slim context (the full app gets it from Spring Boot). */
        @Bean
        static TransactionalEventListenerFactory transactionalEventListenerFactory() {
            return new TransactionalEventListenerFactory();
        }

        /** In-memory stand-in for the Redis store, with the same claim/release behaviour. */
        @Bean
        ProcessedEventStore processedEventStore() {
            Set<String> claimed = ConcurrentHashMap.newKeySet();
            return new ProcessedEventStore() {
                @Override
                public boolean claim(String key) {
                    return claimed.add(key);
                }

                @Override
                public void release(String key) {
                    claimed.remove(key);
                }
            };
        }
    }

    @MockitoBean
    BookingConfirmationEmailService emailService;

    @Autowired
    ApplicationEventPublisher publisher;

    @Autowired
    EmbeddedKafkaBroker broker;

    @Test
    void confirmedBookingSendsOneEmailWithItsDetails() {
        publisher.publishEvent(event("DV-1001"));

        verify(emailService, timeout(WAIT.toMillis())).sendBookingConfirmation(argThat(e ->
                e != null
                        && "DV-1001".equals(e.bookingReference())
                        && "sam@example.com".equals(e.userEmail())
                        && LocalDate.of(2027, 3, 14).equals(e.travelDate())
                        && new BigDecimal("398.00").compareTo(e.totalAmount()) == 0));
    }

    @Test
    void redeliveredEventDoesNotSendASecondEmail() {
        publisher.publishEvent(event("DV-1002"));
        publisher.publishEvent(event("DV-1002"));

        verify(emailService, timeout(WAIT.toMillis()).times(1)).sendBookingConfirmation(argThat(e -> e != null && "DV-1002".equals(e.bookingReference())));
        verify(emailService, after(3000).times(1)).sendBookingConfirmation(argThat(e -> e != null && "DV-1002".equals(e.bookingReference())));
    }

    @Test
    void failingEmailIsRetriedThenSentToTheDeadLetterTopic() {
        doThrow(new IllegalStateException("SES unavailable"))
                .when(emailService).sendBookingConfirmation(argThat(e -> e != null && "DV-FAIL".equals(e.bookingReference())));

        publisher.publishEvent(event("DV-FAIL"));

        // 1 attempt + 2 retries; the claim is released after each failure so every retry really runs
        verify(emailService, timeout(WAIT.toMillis()).times(3)).sendBookingConfirmation(argThat(e -> e != null && "DV-FAIL".equals(e.bookingReference())));
        verify(emailService, after(3000).times(3)).sendBookingConfirmation(argThat(e -> e != null && "DV-FAIL".equals(e.bookingReference())));

        Map<String, Object> props = KafkaTestUtils.consumerProps("dlt-reader", "false", broker);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            consumer.subscribe(List.of(BookingEventTopics.BOOKING_CONFIRMED_DLT));
            ConsumerRecord<String, String> dead = KafkaTestUtils.getSingleRecord(consumer, BookingEventTopics.BOOKING_CONFIRMED_DLT, WAIT);
            assertThat(dead.key()).isEqualTo("DV-FAIL");
            assertThat(dead.value()).contains("DV-FAIL");
        }
    }

    private static BookingConfirmedEvent event(String reference) {
        return new BookingConfirmedEvent(42L, reference, "sam@example.com", "Sam Lee", "Blue Mountains Day Tour",
                "Sydney", LocalDate.of(2027, 3, 14), 2, new BigDecimal("398.00"), "aud", Instant.now());
    }
}
