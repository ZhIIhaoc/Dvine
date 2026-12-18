package com.dvineservice.event;

/** Kafka topic names for booking events. */
public final class BookingEventTopics {

    public static final String BOOKING_CONFIRMED = "dvine.booking-confirmed";

    /** Suffix for dead-letter topics: events that still fail after retries end up there for inspection and replay. */
    public static final String DEAD_LETTER_SUFFIX = "-dlt";

    public static final String BOOKING_CONFIRMED_DLT = BOOKING_CONFIRMED + DEAD_LETTER_SUFFIX;

    private BookingEventTopics() {
    }
}
