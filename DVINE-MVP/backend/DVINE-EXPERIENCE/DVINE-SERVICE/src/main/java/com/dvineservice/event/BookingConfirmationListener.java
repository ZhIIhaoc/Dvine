package com.dvineservice.event;

import com.dvineservice.service.BookingConfirmationEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes BookingConfirmed events and sends the confirmation email.
 * Duplicates are skipped; a failure releases the claim and rethrows, so the error handler can retry
 * and finally route the event to the dead-letter topic.
 */
@Component
@ConditionalOnProperty(name = "dvine.events.kafka.enabled", havingValue = "true")
public class BookingConfirmationListener {

    private static final Logger log = LoggerFactory.getLogger(BookingConfirmationListener.class);

    private final BookingConfirmationEmailService emailService;
    private final ProcessedEventStore processedEvents;

    public BookingConfirmationListener(BookingConfirmationEmailService emailService, ProcessedEventStore processedEvents) {
        this.emailService = emailService;
        this.processedEvents = processedEvents;
    }

    @KafkaListener(
            topics = "${dvine.events.kafka.booking-confirmed-topic:" + BookingEventTopics.BOOKING_CONFIRMED + "}",
            groupId = "${dvine.events.kafka.notifications-group:dvine-notifications}")
    public void onBookingConfirmed(BookingConfirmedEvent event) {
        String key = "booking-confirmed:" + event.bookingReference();
        if (!processedEvents.claim(key)) {
            log.info("Skipping duplicate BookingConfirmed for booking {}", event.bookingReference());
            return;
        }
        try {
            emailService.sendBookingConfirmation(event);
            log.info("Sent confirmation email for booking {}", event.bookingReference());
        } catch (RuntimeException e) {
            processedEvents.release(key);
            throw e;
        }
    }
}
