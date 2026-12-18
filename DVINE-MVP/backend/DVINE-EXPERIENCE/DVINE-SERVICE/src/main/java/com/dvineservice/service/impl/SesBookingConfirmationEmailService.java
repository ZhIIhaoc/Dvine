package com.dvineservice.service.impl;

import com.dvineservice.event.BookingConfirmedEvent;
import com.dvineservice.service.BookingConfirmationEmailService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.Body;
import software.amazon.awssdk.services.ses.model.Content;
import software.amazon.awssdk.services.ses.model.Destination;
import software.amazon.awssdk.services.ses.model.Message;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;

import java.time.format.DateTimeFormatter;

/** Sends booking confirmation emails through AWS SES, the same service DVINE uses for verification emails. */
@Service
public class SesBookingConfirmationEmailService implements BookingConfirmationEmailService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy");

    private final SesClient sesClient;
    private final String fromEmail;

    public SesBookingConfirmationEmailService(SesClient sesClient, @Value("${aws.ses.from-email}") String fromEmail) {
        this.sesClient = sesClient;
        this.fromEmail = fromEmail;
    }

    @Override
    public void sendBookingConfirmation(BookingConfirmedEvent event) {
        if (event.userEmail() == null || event.userEmail().isBlank()) {
            throw new IllegalArgumentException("Booking " + event.bookingReference() + " has no customer email");
        }
        SendEmailRequest request = SendEmailRequest.builder()
                .source(fromEmail)
                .destination(Destination.builder().toAddresses(event.userEmail()).build())
                .message(Message.builder()
                        .subject(Content.builder().charset("UTF-8").data(subject(event)).build())
                        .body(Body.builder().text(Content.builder().charset("UTF-8").data(body(event)).build()).build())
                        .build())
                .build();
        sesClient.sendEmail(request);
    }

    static String subject(BookingConfirmedEvent event) {
        return "Your DVINE booking " + event.bookingReference() + " is confirmed";
    }

    static String body(BookingConfirmedEvent event) {
        String name = event.userName() == null || event.userName().isBlank() ? "there" : event.userName().trim();
        String date = event.travelDate() == null ? "to be confirmed" : event.travelDate().format(DATE);
        String total = event.totalAmount() == null ? "-" : event.totalAmount().toPlainString()
                + (event.currency() == null ? "" : " " + event.currency().toUpperCase());
        return """
                Hi %s,

                Your booking is confirmed. Here are the details:

                Booking reference: %s
                Tour: %s
                Destination: %s
                Travel date: %s
                Guests: %s
                Total paid: %s

                You can view or cancel this booking from your DVINE account (cancellations close 48 hours before travel).

                The DVINE team
                """.formatted(name, event.bookingReference(), nullToDash(event.tourTitle()),
                nullToDash(event.tourDestination()), date, event.quantity() == null ? "-" : event.quantity(), total);
    }

    private static String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
