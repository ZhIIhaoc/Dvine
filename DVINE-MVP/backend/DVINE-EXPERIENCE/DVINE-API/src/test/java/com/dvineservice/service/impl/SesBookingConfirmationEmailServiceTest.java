package com.dvineservice.service.impl;

import com.dvineservice.event.BookingConfirmedEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SesBookingConfirmationEmailServiceTest {

    private final SesClient ses = mock(SesClient.class);
    private final SesBookingConfirmationEmailService service = new SesBookingConfirmationEmailService(ses, "noreply@dvine.test");

    @Test
    void sendsConfirmationToTheCustomerWithBookingDetails() {
        service.sendBookingConfirmation(event("sam@example.com", "Sam Lee"));

        ArgumentCaptor<SendEmailRequest> sent = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(ses).sendEmail(sent.capture());
        SendEmailRequest request = sent.getValue();
        assertThat(request.source()).isEqualTo("noreply@dvine.test");
        assertThat(request.destination().toAddresses()).containsExactly("sam@example.com");
        assertThat(request.message().subject().data()).isEqualTo("Your DVINE booking DV-1001 is confirmed");
        assertThat(request.message().body().text().data())
                .contains("Hi Sam Lee,", "DV-1001", "Blue Mountains Day Tour", "14 March 2027", "Guests: 2", "398.00 AUD");
    }

    @Test
    void missingNameFallsBackToAFriendlyGreeting() {
        assertThat(SesBookingConfirmationEmailService.body(event("sam@example.com", " "))).startsWith("Hi there,");
    }

    @Test
    void refusesToSendWithoutAnEmailAddress() {
        assertThatThrownBy(() -> service.sendBookingConfirmation(event(" ", "Sam Lee")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DV-1001");
        verify(ses, never()).sendEmail(any(SendEmailRequest.class));
    }

    private static BookingConfirmedEvent event(String email, String name) {
        return new BookingConfirmedEvent(42L, "DV-1001", email, name, "Blue Mountains Day Tour", "Sydney",
                LocalDate.of(2027, 3, 14), 2, new BigDecimal("398.00"), "aud", Instant.now());
    }
}
