# Per-client 2FA / MFA flow

A standalone flow beside the existing logins. It verifies the user's password plus one or more OTP factors and ends with
a **single-use ticket**. Existing login and token flows are unchanged.

## Enable per client

Add to the client's `clientSettings` JSON (no migration needed):

```json
{
  "mfa.factors": "SMS_OTP,EMAIL_OTP",
  "mfa.required": 1
}
```

- `mfa.factors`: allowed factors (CSV). Supported: `SMS_OTP`, `EMAIL_OTP`.
- `mfa.required`: factors the user must pass. `1` = 2FA, `2` = MFA with two different factors, `0`/missing = off.

## Flow

```mermaid
sequenceDiagram
    participant C as Client / MFA page
    participant M as MfaService (Redis)
    C ->> M: POST /api/v1/mfa/start (clientId, username, password)
    M -->> C: challengeId, factors, required
    loop until required factors passed
        C ->> M: POST /api/v1/mfa/send (challengeId, factor)
        M -->> C: 204 (code delivered via OtpSender)
        C ->> M: POST /api/v1/mfa/verify (challengeId, factor, code)
        M -->> C: remaining or ticket
    end
    C ->> M: POST /api/v1/mfa/ticket/validate (scope mfa.validate)
    M -->> C: username (ticket consumed)
```

## Enforcement on the password grant

The `custom_password` grant checks the client's policy. If MFA is enabled for that client, `/oauth2/token` also needs
the `mfa_ticket` returned by the MFA flow. Without it the response is `400 mfa_required`; an invalid, reused, or
other-user ticket gives `400 invalid_grant`. Clients with MFA off (or no `mfa.*` keys) behave exactly as before.

```bash
curl -X POST /oauth2/token -u client:secret -d grant_type=custom_password \
  -d username=john -d password=secret -d mfa_ticket=<ticket>
```

## API (`/api/v1/mfa`)

```bash
curl -X POST /api/v1/mfa/start  -H 'Content-Type: application/json' \
  -d '{"clientId":"web","username":"john","password":"secret"}'
curl -X POST /api/v1/mfa/send   -H 'Content-Type: application/json' \
  -d '{"challengeId":"...","factor":"SMS_OTP"}'
curl -X POST /api/v1/mfa/verify -H 'Content-Type: application/json' \
  -d '{"challengeId":"...","factor":"SMS_OTP","code":"123456"}'
# service-to-service; bearer token needs scope mfa.validate
curl -X POST /api/v1/mfa/ticket/validate -H 'Authorization: Bearer <jwt>' \
  -H 'Content-Type: application/json' -d '{"clientId":"web","ticket":"..."}'
```

Errors return `errorCode`: `MFA_NOT_REQUIRED`, `MFA_FACTOR_NOT_ALLOWED`, `MFA_CODE_INVALID`, `MFA_CODE_EXPIRED`,
`MFA_TOO_MANY_ATTEMPTS`, `MFA_RESEND_TOO_SOON`, `MFA_CHALLENGE_INVALID`, `MFA_TICKET_INVALID`.

An MVC page is available at `/mfa` (login → code → done).

## Properties

| Property              | Default            |
|-----------------------|--------------------|
| `mfa.code-ttl`        | `PT3M`             |
| `mfa.challenge-ttl`   | `PT10M`            |
| `mfa.ticket-ttl`      | `PT5M`             |
| `mfa.resend-cooldown` | `PT30S`            |
| `mfa.max-attempts`    | `3`                |
| `mfa.log-codes`       | `false` (dev only) |

## Security notes

Codes are SecureRandom, stored hashed, compared in constant time, single use, attempt-limited and resend-throttled.

## Extending

- **Real delivery**: provide a `@Primary` `OtpSender` bean (default `LoggingOtpSender` only logs).
- **TOTP**: add a `FactorType` and handle it in `MfaService.send/verify`.
