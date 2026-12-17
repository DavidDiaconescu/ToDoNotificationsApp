# JWT concepts

Contents: authentication vs authorization · anatomy of a JWT · worked example · HS256 vs RS256 · registered claims · stateless tokens vs server sessions · where the client stores the token · revocation and logout · password hashing · mapping to Spring Security terms

## Authentication vs authorization

| | Question | Failure status | In this skill |
|---|---|---|---|
| Authentication | Who is calling? | **401** Unauthorized (the name is historical; it means "unauthenticated") | No, bad, or expired token |
| Authorization | May this caller do this? | **403** Forbidden | Authenticated but missing a role (not used by the baseline) |

Resource ownership is a third case: a user asking for another user's todo gets **404**, so the API does not reveal that the id exists.

## Anatomy of a JWT

A JSON Web Token (RFC 7519) in its signed form (JWS, RFC 7515) is three base64url strings joined by dots:

```
<header>.<payload>.<signature>
```

- **Header**: JSON describing the token, at least `alg` (signing algorithm). jjwt writes `{"alg":"HS256"}`; some libraries add `"typ":"JWT"`.
- **Payload**: JSON *claims* about the subject: who it is, when the token was issued, when it expires, plus any custom claims.
- **Signature**: `HMACSHA256(base64url(header) + "." + base64url(payload), secret)` for HS256.

Base64url is an **encoding**, not encryption: anyone holding the token can read the header and payload. Never put secrets (passwords, personal data you would not show the user) in a JWT. The signature guarantees **integrity and origin**: only someone with the key can produce a signature that verifies, and changing a single character of the header or payload makes verification fail.

## Worked example (a decoded token)

This token was issued by the skill's `JwtService` for user `alice` (id 1), with the **development-only** secret from `application.properties` and a 60-minute expiry:

```
eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIiwidXNlcm5hbWUiOiJhbGljZSIsImlhdCI6MTc5NzQzNzc2OCwiZXhwIjoxNzk3NDQxMzY4fQ.vTGBn1C0KWeGRd7yZk2NuQS_3XldLBtzEIfuxCGsq7c
```

| Part | Encoded | Decoded |
|---|---|---|
| Header | `eyJhbGciOiJIUzI1NiJ9` | `{"alg":"HS256"}` |
| Payload | `eyJzdWIiOiIxIiwidXNl...` | `{"sub":"1","username":"alice","iat":1797437768,"exp":1797441368}` |
| Signature | `vTGBn1C0KWeGRd7yZk2N...` | 32 bytes of HMAC-SHA256 output (not readable) |

Reading the claims:

- `sub` = `"1"`: the subject, the user id. The server turns it into the principal. It is a string by specification.
- `username` = `"alice"`: a custom claim, convenient for display; not used for authorization.
- `iat` = 1797437768 = 2026-12-16T16:16:08Z: issued at (seconds since 1970-01-01 UTC).
- `exp` = 1797441368 = 2026-12-16T17:16:08Z: expires 3600 s after `iat`. After this instant the server rejects the token with 401.

Decode it yourself (no key needed, which is the point):

```bash
echo "$TOKEN" | jq -R 'split(".")[1] | @base64d | fromjson'
```

What verification does, step by step: split on `.`; decode the header and check that `alg` is the expected one (HS256); recompute the HMAC over the first two parts with the server's secret and compare it with the third part in constant time; decode the payload; reject if `exp` is in the past (by the server's clock, optionally with a small skew allowance). Only then is `sub` trusted. If an attacker changes `"sub":"1"` to `"sub":"2"`, the recomputed HMAC no longer matches and the token is rejected.

## HS256 vs RS256

| | HS256 (HMAC + SHA-256) | RS256 (RSA signature + SHA-256) |
|---|---|---|
| Key | One shared secret, at least 256 bits | Private key signs, public key verifies |
| Who can verify | Anyone with the secret, who can then also **issue** tokens | Anyone with the public key, who **cannot** issue tokens |
| Key distribution | The secret must reach every verifying service privately | Public keys can be published (JWKS endpoint, `kid` header for rotation) |
| Speed and size | Fast, 32-byte signature | Slower signing, 256-byte signature (2048-bit key) |
| Fits | One application (or a few trusted services) issues and verifies | An identity provider issues; many services verify |

ES256 (ECDSA) is the asymmetric alternative with smaller keys and signatures. This skill uses HS256 because one Spring Boot app both issues and verifies its tokens. Never accept the algorithm a token *claims* blindly: the classic attacks are `alg: none` (no signature) and switching RS256 to HS256 using the public key as the HMAC secret. jjwt's `verifyWith(SecretKey)` only accepts HMAC algorithms that match the key and rejects unsigned tokens.

## Registered claims (RFC 7519)

| Claim | Meaning | In this skill |
|---|---|---|
| `sub` | Subject: whom the token is about | User id (string) |
| `iat` | Issued at | Set |
| `exp` | Expiration time | Set: `iat` + 60 min |
| `nbf` | Not valid before | Not used |
| `iss` | Issuer | Not used (one issuer); add it when several issuers exist |
| `aud` | Audience: who the token is for | Not used; add it when one IdP serves several APIs |
| `jti` | Unique token id | Not used; needed for a deny-list |

## Stateless tokens vs server sessions

| | Stateless JWT (this skill) | Server session (`JSESSIONID` cookie) |
|---|---|---|
| Where identity lives | In the signed token, held by the client | In server memory or a store, referenced by a random cookie |
| Per-request cost | Verify an HMAC (no database) | Look up the session |
| Several instances | Trivial if all share the secret | Sticky sessions or a shared store (Spring Session + Redis) |
| Logout / revocation | Hard: the token stays valid until `exp` | Trivial: delete the session |
| CSRF | None when sent in the `Authorization` header | Cookies are sent automatically, so CSRF protection is required |
| Size | Hundreds of bytes per request | A short cookie |

Neither is "more secure" in general. Tokens suit APIs consumed by SPAs, mobile apps and other services; sessions suit server-rendered web apps and cases that need instant logout.

## Where the client stores the token

| Storage | Readable by page scripts (XSS) | Sent automatically (CSRF) | Survives reload | Notes |
|---|---|---|---|---|
| `localStorage` (this skill) | Yes | No | Yes | Simple; any XSS bug can steal the token |
| `sessionStorage` | Yes | No | Per tab | Same XSS exposure, shorter life |
| In-memory variable | Hard to reach | No | No | User signs in again after reload unless a refresh cookie exists |
| `HttpOnly; Secure; SameSite` cookie | No | Yes | Yes | Best against XSS theft, but needs CSRF protection and a cookie-based server design |

The common production pattern is a short-lived access token in memory plus a refresh token in an `HttpOnly` cookie. This skill keeps `localStorage` and documents the trade-off; protecting against XSS matters either way, because an attacker running scripts in the page can call the API as the user even without reading the token.

## Revocation and logout

A signed token is valid until `exp`; the server has no record to delete. Options, in increasing cost:

1. **Short expiry** (5 to 60 minutes) bounds the damage. Client-side logout deletes the token from storage; a copy stolen earlier still works until `exp`.
2. **Refresh tokens**: long-lived, stored server-side, revocable, rotated on use; access tokens stay short.
3. **Deny-list** of revoked `jti` values until their `exp`, checked on every request: reintroduces server state.
4. **Token version per user** (a counter claim compared with the database): "log out everywhere" by incrementing it; costs one lookup per request.
5. **Rotating the signing secret** invalidates every token at once (all users signed out).

## Password hashing

Passwords are never stored or compared in plain text, and never encrypted (encryption is reversible). They are **hashed** with a slow, salted function: BCrypt, scrypt or Argon2. `BCryptPasswordEncoder(10)` produces strings like `$2a$10$<22-char salt><31-char hash>` (60 characters). `$2a$` is the version, `10` the cost (2^10 key-expansion rounds); the random salt is embedded, so the same password gives a different hash each time, and verification uses `matches(raw, hash)`, never `equals`. BCrypt only uses the first 72 bytes of the password.

## Mapping to Spring Security terms

| Concept | Spring Security | In this skill |
|---|---|---|
| Ordered request checks | `SecurityFilterChain` (a list of servlet filters) | Built in `SecurityConfig` |
| "Who is calling" | `Authentication` (principal, credentials, authorities, `isAuthenticated`) | `UsernamePasswordAuthenticationToken.authenticated(AuthenticatedUser, null, [])` |
| Per-request storage | `SecurityContextHolder` -> `SecurityContext` -> `Authentication` (thread-local) | Set by `JwtAuthenticationFilter` |
| Reading the user in a controller | `@AuthenticationPrincipal` | `@AuthenticationPrincipal AuthenticatedUser user` |
| Password hashing | `PasswordEncoder` | `BCryptPasswordEncoder(10)` bean |
| URL rules | `authorizeHttpRequests(...)` | `permitAll()` for public and auth routes, `authenticated()` for the rest |
| What a 401 looks like | `AuthenticationEntryPoint` | `RestAuthenticationEntryPoint` |
| What a 403 looks like | `AccessDeniedHandler` | `RestAccessDeniedHandler` |
| No server session | `SessionCreationPolicy.STATELESS` | Set |
| Framework-provided JWT support | OAuth2 Resource Server (`JwtDecoder`, `BearerTokenAuthenticationFilter`) | Option B in Propose mode; not used by the default |
