package com.dvineservice.service.impl;

import com.dvinedao.domain.Booking;
import com.dvinedao.mapper.BookingMapper;
import com.dvineservice.event.BookingConfirmedEvent;
import com.dvineservice.exception.BookingNotFoundException;
import com.stripe.model.checkout.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceConfirmBookingEventTest {

    @Mock
    BookingMapper bookingMapper;

    @Mock
    ApplicationEventPublisher eventPublisher;

    @InjectMocks
    BookingServiceImpl bookingService;

    @Test
    void confirmingABookingSavesItThenRaisesBookingConfirmed() {
        Booking booking = new Booking();
        booking.setBookingId(7L);
        booking.setBookingReference("DV-0007");
        booking.setStatus(Booking.BookingStatus.PENDING);
        booking.setUserEmail("sam@example.com");
        booking.setUserName("Sam Lee");
        booking.setTourTitle("Harbour Kayak");
        booking.setTravelDate(LocalDate.of(2027, 1, 20));
        booking.setQuantity(3);
        booking.setTotalAmount(new BigDecimal("450.00"));
        booking.setCurrency("aud");
        when(bookingMapper.findById(7L)).thenReturn(booking);
        Session session = mock(Session.class);
        when(session.getId()).thenReturn("cs_test_123");

        bookingService.confirmBooking(7L, session);

        assertThat(booking.getStatus()).isEqualTo(Booking.BookingStatus.CONFIRMED);
        verify(bookingMapper).updateBooking(booking);
        ArgumentCaptor<BookingConfirmedEvent> raised = ArgumentCaptor.forClass(BookingConfirmedEvent.class);
        verify(eventPublisher).publishEvent(raised.capture());
        BookingConfirmedEvent event = raised.getValue();
        assertThat(event.bookingReference()).isEqualTo("DV-0007");
        assertThat(event.userEmail()).isEqualTo("sam@example.com");
        assertThat(event.quantity()).isEqualTo(3);
        assertThat(event.confirmedAt()).isNotNull();
    }

    @Test
    void unknownBookingRaisesNoEvent() {
        when(bookingMapper.findById(99L)).thenReturn(null);

        assertThatThrownBy(() -> bookingService.confirmBooking(99L, mock(Session.class)))
                .isInstanceOf(BookingNotFoundException.class);
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }
}
