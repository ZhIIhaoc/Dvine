package com.dvineservice.event;

/**
 * Remembers which events have been handled, so a redelivered Kafka message does not send a second email.
 * Kafka delivers at least once; this makes the email side effectively once.
 */
public interface ProcessedEventStore {

    /** Claims the key. Returns true the first time it is claimed, false if it was already claimed. */
    boolean claim(String key);

    /** Gives the key back after a failure, so a retry can handle the event again. */
    void release(String key);
}
