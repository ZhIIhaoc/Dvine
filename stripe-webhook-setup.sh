#!/usr/bin/env bash
set +x
set -euo pipefail
cd "$(dirname "$0")"

# Use the same Stripe account for the signing secret and the listener.
# Never write the secret to shared files, command arguments or logs.
if ! secret=$(docker compose run --rm -T --no-deps stripe-cli listen --print-secret 2>/dev/null) ||
   [[ ! "$secret" =~ ^whsec_[[:alnum:]]+$ ]]; then
    echo "Cannot initialise Stripe. Check Docker and the Stripe test key in .env." >&2
    exit 1
fi
export STRIPE_WEBHOOK_SECRET="$secret"
unset secret
docker compose up -d db redis
docker compose up -d backend frontend stripe-cli
echo "Payment services started."
