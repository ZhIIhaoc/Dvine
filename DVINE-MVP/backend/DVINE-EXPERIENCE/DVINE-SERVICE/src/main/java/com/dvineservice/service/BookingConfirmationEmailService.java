package com.dvineservice.service;

import com.dvineservice.event.BookingConfirmedEvent;

/** Sends the email a customer receives once their booking is confirmed. */
public interface BookingConfirmationEmailService {

    void sendBookingConfirmation(BookingConfirmedEvent event);
}
