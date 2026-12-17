# Local Stripe webhooks

Complete the [local configuration](README.md#quick-start) first. Use a dedicated Stripe test account. The API initialises subscription products when a Stripe key is configured.

1. Put a new test key in `STRIPE_SECRET_KEY` in your private root `.env`. Keep `STRIPE_WEBHOOK_SECRET` empty for the helper.
2. Run `bash stripe-webhook-setup.sh` from the repository root. The helper obtains the signing secret from the Stripe CLI and injects it into the API at runtime. The listener forwards events to `/webhooks/stripe`.
3. Complete a test checkout and check its status on the user dashboard. Rerun the helper after changing accounts or recreating containers.

If running the API outside Docker, use an authenticated Stripe CLI listener with `stripe listen --forward-to localhost:8080/webhooks/stripe`. Provide its signing secret to the API through `STRIPE_WEBHOOK_SECRET` before startup. Do not share the listener output.

Keep credentials out of browser code, screenshots, shell history and support tickets. Docker administrators can inspect container environments. Use a managed secret store in hosted environments.
