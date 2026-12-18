package com.dvineservice.event;

/** Kafka topic names for booking events. */
public final class BookingEventTopics {

    public static final String BOOKING_CONFIRMED = "dvine.booking-confirmed";

    /** Dead-letter topic: events that still fail after retries end up here for inspection and replay. */
    public static final String BOOKING_CONFIRMED_DLT = BOOKING_CONFIRMED + ".DLT";

    private BookingEventTopics() {
    }
}
