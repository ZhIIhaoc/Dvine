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

## Quick start

To explore the catalogue locally, use **Docker Desktop** for MySQL and Redis, **Java 17** and **Maven** for the API, and **Node.js 22** with npm for the web app. Run the commands below from the repository root in a Bash or Zsh shell.

### 1. Start the data services

```bash
git clone https://github.com/ZhIIhaoc/Dvine.git
cd Dvine
docker compose up -d db redis
docker compose logs -f db
```

Wait for MySQL to finish initialisation and accept connections on port 3306. Press Ctrl+C to leave the log view. The containers keep running. MySQL loads the [schema and sample data](DVINE-MVP/db) only when its data volume is empty.

### 2. Start the API

```bash
cd DVINE-MVP/backend/DVINE-EXPERIENCE
mvn -DskipTests package
java -jar DVINE-API/target/DVINE-API-0.0.1-SNAPSHOT.jar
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
| Stripe Checkout and subscriptions | Set `STRIPE_SECRET_KEY` and `STRIPE_PUBLIC_KEY` for the same test account. |
| Payment confirmation | Run `stripe listen --forward-to localhost:8080/webhooks/stripe` with the authenticated Stripe CLI. Set `STRIPE_WEBHOOK_SECRET` in the API terminal to the signing secret from that listener. Keep the listener running. |
| Verification email | Configure Amazon SES credentials, region and a verified sender under `aws.ses`. |
| Image uploads | Configure Amazon S3 credentials, region and bucket under `aws.s3`. |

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

[GitHub Actions](.github/workflows/ci-cd.yml) runs two jobs in parallel on pull requests into `main` and pushes to `main`. The frontend job runs Vitest and builds the production bundle. The backend job builds all Maven modules and runs the isolated Mockito tests in `AuthControllerTest`.

To run the same test suites locally after installing dependencies, start at the repository root.

```bash
(cd DVINE-MVP/frontend && npm test -- --run)
(cd DVINE-MVP/backend/DVINE-EXPERIENCE && mvn test -Dtest=AuthControllerTest -Dsurefire.failIfNoSpecifiedTests=false)
```

Spring integration tests and Cypress end-to-end tests run separately and require additional services. See the [backend test plan](docs/backend-testing.md), [component tests](DVINE-MVP/frontend/COMPONENT_TESTING_GUIDE.md) and [Cypress guide](DVINE-MVP/frontend/E2E_TESTING_GUIDE.md).

### Versioned releases

Pushing a tag such as `v1.0.0` reruns both jobs. When both pass, the workflow publishes `frontend.tar.gz`, `backend.jar` and `SHA256SUMS` to [GitHub Releases](https://github.com/ZhIIhaoc/Dvine/releases).

The release JAR excludes `application.yml`. Supply your own configuration in the working directory when running `java -jar backend.jar`. Serve the extracted frontend with a fallback to `index.html` for client-side routes. Deployment to a live server is a separate step.
