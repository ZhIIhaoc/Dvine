# DVINE · Wine tour booking platform

DVINE connects travellers with wine tour operators. Travellers can compare trips, book places and pay through Stripe. Operators submit tours for review, and managers decide which listings appear in the catalogue.

[Quick start](#quick-start) · [Architecture](#architecture) · [API reference](DVINE-MVP/backend/DVINE-EXPERIENCE/DVINE-API/src/main/resources/static/OpenAPI.yaml) · [Tests and releases](#tests-and-releases)

## Explore the product

| Role | What you can do | Where to start |
| --- | --- | --- |
| Traveller | Filter tours by location, duration and price. Compare regular and premium rates, then choose a tour and check out. | [Catalogue](DVINE-MVP/frontend/src/pages/Catalogue.jsx) |
| Member | Review bookings and payments, manage your profile and share photos through DVINE Moments. | `/user-dashboard` and `/dvine-moments` |
| Tour operator | Submit a tour with photos and pricing, then track its approval status. | `/partner-dashboard` |
| Manager | Review submissions, manage featured tours and look up bookings. | `/admin-dashboard` |

### How a booking is confirmed

1. A traveller chooses a tour and the number of places. DVINE records the applicable price per person and creates a pending booking.
2. Stripe Checkout handles payment and redirects the traveller back to DVINE.
3. Stripe also sends a signed event to [the webhook controller](DVINE-MVP/backend/DVINE-EXPERIENCE/DVINE-API/src/main/java/com/dvineapi/controller/StripeWebhookController.java). The backend processes the payment event and confirms the booking independently of the browser redirect.
4. Once the booking is saved, DVINE publishes a `BookingConfirmed` event to Kafka and a consumer emails the traveller their confirmation. See [booking events](docs/EVENTS.md).

## Quick start

To explore the catalogue locally, use **Docker Desktop** for MySQL and Redis, **Java 17** and **Maven** for the API, and **Node.js 22** with npm for the web app. Run the commands below from the repository root in a Bash or Zsh shell.

### 1. Start the data services

```bash
git clone https://github.com/ZhIIhaoc/Dvine.git
cd Dvine
# Create a private file once. The subshell refuses to overwrite an existing .env.
(
  set -euC
  umask 077
  db_password=$(openssl rand -hex 24)
  signing_key=$(openssl rand -hex 32)
  printf 'SPRING_DATASOURCE_PASSWORD=%s\nJWT_SECRET=%s\n' "$db_password" "$signing_key" > .env
)
docker compose up -d db redis
docker compose logs -f db
```

The command uses OpenSSL. See [.env.example](.env.example) for optional settings. Keep the root `.env` private. Changing the file does not rotate an existing MySQL account. Update that account separately and use the matching password. A new JWT key invalidates existing tokens.

To also start Kafka for [booking events](docs/EVENTS.md), and wait until every service is ready, run `scripts/dev-up.sh` instead.

Wait for MySQL to finish initialisation and accept connections on port 3306. Press Ctrl+C to leave the log view. The containers keep running. MySQL loads the [schema and sample data](DVINE-MVP/db) only when its data volume is empty.

### 2. Start the API

```bash
cd DVINE-MVP/backend/DVINE-EXPERIENCE
mvn -DskipTests package
java -jar DVINE-API/target/DVINE-API-0.0.1-SNAPSHOT.jar --spring.config.additional-location="file:../../../.env[.properties]"
```

Keep this terminal open. Visit [Swagger UI](http://localhost:8080/swagger-ui/index.html) to inspect the API. The local configuration expects MySQL on port 3306 and Redis on port 6379.

### 3. Start the web app

Open another terminal at the repository root.

```bash
cd DVINE-MVP/frontend
npm ci --legacy-peer-deps
npm run dev
```

Open [DVINE](http://localhost:5173), select **Explore Now**, and open a tour to compare prices. You can also go straight to the [catalogue](http://localhost:5173/catalogue).

To stop, press Ctrl+C in each application terminal and run `docker compose down` from the repository root. This keeps the database volume for your next session.

<details>
<summary>Optional setup for payments, email and image uploads</summary>

Use your own test credentials. Keep them outside version control and override the Spring settings through environment variables before starting the API.

| Feature | Configuration |
| --- | --- |
| Stripe Checkout and subscriptions | Set `STRIPE_SECRET_KEY` for a test account. The backend initialises subscription products at startup. See the [webhook guide](STRIPE_WEBHOOK_GUIDE.md). |
| Payment confirmation | Run `stripe listen --forward-to localhost:8080/webhooks/stripe` with the authenticated Stripe CLI. Set `STRIPE_WEBHOOK_SECRET` in the API terminal to the signing secret from that listener. Keep the listener running. |
| Verification email | Configure the region and a verified sender under `aws.ses`. |
| Image uploads | Configure the region and bucket under `aws.s3`. |

S3 and SES use the AWS SDK default credential chain. For a local Java process use a dedicated AWS profile or temporary environment credentials. Compose forwards the optional AWS variables from the root `.env` to the backend only. Never put credentials in `VITE_*` variables.

See the [Spring configuration](DVINE-MVP/backend/DVINE-EXPERIENCE/DVINE-API/src/main/resources/application.yml) for the property names. The bundled settings are for local development. Use separate credentials and a private JWT signing key for any hosted environment.

</details>

## Architecture

```mermaid
flowchart LR
    UI[React + Material UI] -->|REST / JWT| API[Spring Boot API]
    API --> Service[Business services]
    Service --> DAO[MyBatis]
    DAO --> DB[(MySQL)]
    Service --> Cache[(Redis)]
    Service --> Stripe[Stripe Checkout]
    Stripe -->|Webhooks| API
    Service --> AWS[S3 and SES]
    Service -->|BookingConfirmed| Kafka[(Kafka)]
    Kafka --> Notify[Confirmation emails] --> AWS
```

| Directory | Responsibility |
| --- | --- |
| [frontend](DVINE-MVP/frontend/src) | React pages, reusable components and API calls, built with Vite |
| [DVINE-API](DVINE-MVP/backend/DVINE-EXPERIENCE/DVINE-API/src/main) | REST controllers, request handling and application configuration |
| [DVINE-SERVICE](DVINE-MVP/backend/DVINE-EXPERIENCE/DVINE-SERVICE/src/main) | Tour approvals, booking rules, payment events and Redis-backed authentication |
| [DVINE-DAO](DVINE-MVP/backend/DVINE-EXPERIENCE/DVINE-DAO/src/main) | MyBatis mappers and persistence models |
| [db](DVINE-MVP/db) | Database schema and development fixtures |

## Tests and releases

[![CI/CD](https://github.com/ZhIIhaoc/Dvine/actions/workflows/ci-cd.yml/badge.svg?branch=main)](https://github.com/ZhIIhaoc/Dvine/actions/workflows/ci-cd.yml)

[GitHub Actions](.github/workflows/ci-cd.yml) checks tracked files for common credential patterns and runs two build jobs in parallel on pull requests into `main` and pushes to `main`. The frontend job runs Vitest and builds the production bundle. The backend job builds all Maven modules and runs the isolated Mockito tests in `AuthControllerTest` plus the booking-event tests, including an end-to-end test against an embedded Kafka broker.

To run the same test suites locally after installing dependencies, start at the repository root.

```bash
(cd DVINE-MVP/frontend && npm test -- --run)
(cd DVINE-MVP/backend/DVINE-EXPERIENCE && mvn test -Dtest=AuthControllerTest -Dsurefire.failIfNoSpecifiedTests=false)
```

Spring integration tests and Cypress end-to-end tests run separately and require additional services. See the [backend test plan](docs/backend-testing.md), [component tests](DVINE-MVP/frontend/COMPONENT_TESTING_GUIDE.md) and [Cypress guide](DVINE-MVP/frontend/E2E_TESTING_GUIDE.md).

### Versioned releases

Pushing a tag such as `v1.0.0` reruns all three checks. When all pass, the workflow publishes `frontend.tar.gz`, `backend.jar` and `SHA256SUMS` to [GitHub Releases](https://github.com/ZhIIhaoc/Dvine/releases).

The release JAR excludes `application.yml`. Supply your own configuration in the working directory when running `java -jar backend.jar`. Serve the extracted frontend with a fallback to `index.html` for client-side routes. Deployment to a live server is a separate step.
