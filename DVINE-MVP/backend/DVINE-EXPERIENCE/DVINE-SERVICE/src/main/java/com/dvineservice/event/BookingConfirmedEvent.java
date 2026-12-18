package com.dvineservice.event;

import com.dvinedao.domain.Booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Raised when a booking's payment succeeds and the booking becomes CONFIRMED.
 * Published to Kafka (after the database transaction commits) and consumed to send the confirmation email.
 * The booking reference is used as the Kafka message key, so all events for one booking stay in order.
 */
public record BookingConfirmedEvent(
        Long bookingId,
        String bookingReference,
        String userEmail,
        String userName,
        String tourTitle,
        String tourDestination,
        LocalDate travelDate,
        Integer quantity,
        BigDecimal totalAmount,
        String currency,
        Instant confirmedAt
) {
    public static BookingConfirmedEvent from(Booking booking) {
        return new BookingConfirmedEvent(
                booking.getBookingId(),
                booking.getBookingReference(),
                booking.getUserEmail(),
                booking.getUserName(),
                booking.getTourTitle(),
                booking.getTourDestination(),
                booking.getTravelDate(),
                booking.getQuantity(),
                booking.getTotalAmount(),
                booking.getCurrency(),
                Instant.now()
        );
    }
}
