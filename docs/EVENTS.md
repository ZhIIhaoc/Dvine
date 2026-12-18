# Booking events (Kafka)

When a booking's payment succeeds, DVINE publishes a `BookingConfirmed` event to Kafka, and a consumer sends the customer their confirmation email. Confirming the booking and notifying the customer are decoupled: a slow or failing email service never delays or rolls back the booking.

```mermaid
sequenceDiagram
    participant Stripe
    participant API as Webhook controller
    participant Booking as BookingServiceImpl
    participant Bridge as KafkaBookingEventBridge
    participant Kafka as Kafka: dvine.booking-confirmed
    participant Listener as BookingConfirmationListener
    participant SES as AWS SES

    Stripe->>API: checkout.session.completed
    API->>Booking: confirmBooking()
    Booking->>Booking: status = CONFIRMED, raise BookingConfirmedEvent
    Note over Booking,Bridge: database transaction commits
    Bridge->>Kafka: publish (key = booking reference)
    Kafka->>Listener: deliver
    Listener->>SES: send confirmation email
```

The feature is off by default. Turn it on with `DVINE_EVENTS_KAFKA_ENABLED=true` (or `--dvine.events.kafka.enabled=true`), and point it at a broker with `SPRING_KAFKA_BOOTSTRAP_SERVERS` (default `localhost:29092`). When it is off, no Kafka beans are created and DVINE behaves as before.

## Design decisions

| Concern | What DVINE does | Where |
| --- | --- | --- |
| Don't email about bookings that were rolled back | The event is a Spring application event, forwarded to Kafka by a `@TransactionalEventListener` only **after the transaction commits**. | `KafkaBookingEventBridge` |
| Keep one booking's events in order | The booking reference is the message key, so its events always land on the same partition. | `KafkaBookingEventBridge` |
| Kafka delivers at least once | The listener claims `booking-confirmed:<reference>` in Redis (`SET NX`, 7-day expiry) before sending, so a redelivered event is skipped. If sending fails the claim is released, so a retry can try again. | `BookingConfirmationListener`, `RedisProcessedEventStore` |
| Temporary failures (SES down) | Retried twice, one second apart. | `KafkaEventsConfig` |
| Permanent failures | After the retries, the event goes to the dead-letter topic `dvine.booking-confirmed-dlt` for inspection and replay. Messages that can't be deserialised skip the retries. | `KafkaEventsConfig` |
| Safe producer | `acks=all` with idempotence enabled. | `KafkaEventsConfig` |
| Message format | JSON with type headers, trusted only for `com.dvineservice.event`. Set in code, not in `application.yml`, because the release JAR ships without that file. Avro with a schema registry would be the next step if other services consume these events. | `KafkaEventsConfig` |

## Run it locally

```bash
scripts/dev-up.sh          # MySQL, Redis and Kafka, waits for each, creates the topics
```

Then start the API with events on (the script prints the exact command), complete a test booking with the Stripe CLI (see [STRIPE_WEBHOOK_GUIDE.md](../STRIPE_WEBHOOK_GUIDE.md)), and watch the event arrive:

```bash
scripts/dev-up.sh --watch  # prints "<booking reference> | <event JSON>" as events are published
scripts/dev-up.sh --all    # or run the backend and frontend in containers too
scripts/dev-up.sh --down   # stop everything
```

## Tests

| Test | What it proves |
| --- | --- |
| `BookingConfirmedKafkaFlowTest` | Against an embedded Kafka broker: an event reaches the listener and sends one email with the right details; a duplicate sends no second email; a failing email is retried twice and then lands on the dead-letter topic. |
| `BookingServiceConfirmBookingEventTest` | Confirming a booking saves it and raises `BookingConfirmedEvent`; an unknown booking raises nothing. |
| `SesBookingConfirmationEmailServiceTest` | The email goes to the customer with the reference, tour, date, guests and total, and is refused without an address. |

All three run in CI with the rest of the backend tests.
