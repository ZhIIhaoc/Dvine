#!/usr/bin/env bash
# Start DVINE's local services (MySQL, Redis, Kafka), wait until each is ready, and create the Kafka topics.
#
#   scripts/dev-up.sh            start MySQL, Redis and Kafka, then print how to run the API and web app
#   scripts/dev-up.sh --all      also build and start the backend and frontend containers
#   scripts/dev-up.sh --watch    stream booking events from Kafka as they are published (Ctrl+C to stop)
#   scripts/dev-up.sh --down     stop everything (data volumes are kept)
set -euo pipefail

cd "$(dirname "$0")/.."

TOPIC="dvine.booking-confirmed"
PARTITIONS=3
TIMEOUT_SECONDS=120

info() { printf '\033[1;34m==>\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31merror:\033[0m %s\n' "$*" >&2; exit 1; }

usage() {
    sed -n '2,7p' "$0" | sed 's/^# \{0,1\}//'
}

compose() { docker compose "$@"; }

# Polls a command until it succeeds or TIMEOUT_SECONDS passes.
wait_for() {
    local name=$1; shift
    local waited=0
    printf '    waiting for %s' "$name"
    until "$@" > /dev/null 2>&1; do
        if (( waited >= TIMEOUT_SECONDS )); then
            printf '\n'
            fail "$name was not ready after ${TIMEOUT_SECONDS}s. Check: docker compose logs $name"
        fi
        printf '.'
        sleep 2
        waited=$((waited + 2))
    done
    printf ' ready\n'
}

check_prerequisites() {
    command -v docker > /dev/null || fail "Docker is not installed. Install Docker Desktop first."
    docker info > /dev/null 2>&1 || fail "Docker is not running. Start Docker Desktop and try again."
    compose version > /dev/null 2>&1 || fail "'docker compose' is not available. Update Docker Desktop."
}

ensure_env_file() {
    if [[ -f .env ]]; then
        return
    fi
    command -v openssl > /dev/null || fail "No .env file and openssl is not installed to generate one. See .env.example."
    info "No .env found, creating one with random local secrets"
    (
        set -C
        umask 077
        printf 'SPRING_DATASOURCE_PASSWORD=%s\nJWT_SECRET=%s\nDVINE_EVENTS_KAFKA_ENABLED=true\n' \
            "$(openssl rand -hex 24)" "$(openssl rand -hex 32)" > .env
    )
}

db_password() {
    # Read one key from .env without executing the file.
    grep -E '^SPRING_DATASOURCE_PASSWORD=' .env | tail -n 1 | cut -d= -f2-
}

create_topic() {
    compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
        --create --if-not-exists --topic "$1" --partitions "$PARTITIONS" --replication-factor 1 > /dev/null
    printf '    topic %s\n' "$1"
}

start_services() {
    check_prerequisites
    ensure_env_file
    local password
    password=$(db_password)
    [[ -n "$password" ]] || fail "SPRING_DATASOURCE_PASSWORD is empty in .env"

    info "Starting MySQL, Redis and Kafka"
    compose up -d db redis kafka

    info "Waiting for services"
    wait_for db compose exec -T -e MYSQL_PWD="$password" db mysqladmin ping -h 127.0.0.1 -uroot --silent
    wait_for redis compose exec -T redis redis-cli ping
    wait_for kafka compose exec -T kafka /opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server localhost:9092

    info "Creating Kafka topics"
    create_topic "$TOPIC"
    create_topic "$TOPIC.DLT"
}

print_next_steps() {
    cat <<'EOF'

Services are up: MySQL localhost:3306, Redis localhost:6379, Kafka localhost:29092

Run the API with booking events turned on:
  cd DVINE-MVP/backend/DVINE-EXPERIENCE
  mvn -DskipTests package
  java -jar DVINE-API/target/DVINE-API-0.0.1-SNAPSHOT.jar \
    --spring.config.additional-location="file:../../../.env[.properties]" \
    --dvine.events.kafka.enabled=true

Watch booking events arrive:  scripts/dev-up.sh --watch
EOF
}

case "${1:-}" in
    "")
        start_services
        print_next_steps
        ;;
    --all)
        start_services
        info "Building and starting the backend and frontend"
        compose up -d --build backend frontend
        wait_for backend curl -fsS http://localhost:8080/swagger-ui/index.html
        info "DVINE is running: web app http://localhost:5173, API http://localhost:8080/swagger-ui/index.html"
        ;;
    --watch)
        check_prerequisites
        info "Streaming $TOPIC (key = booking reference). Press Ctrl+C to stop."
        compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
            --topic "$TOPIC" --from-beginning --property print.key=true --property key.separator=' | '
        ;;
    --down)
        check_prerequisites
        info "Stopping DVINE services (data volumes are kept)"
        compose down
        ;;
    -h|--help)
        usage
        ;;
    *)
        usage
        fail "unknown option: $1"
        ;;
esac
