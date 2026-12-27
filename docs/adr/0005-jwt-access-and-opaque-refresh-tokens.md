# 5. Short JWT access tokens and single-use refresh tokens

**Status:** accepted

**Decision.**
- **Access token:** a JWT signed with HS256, valid 15 minutes, carrying the user id and roles. Checked without a database call.
- **Refresh token:** 256 random bits, valid 7 days, stored only as a SHA-256 hash. Each use replaces it.
- **Reuse:** a refresh token that comes back a second time ends that whole login session, because it may be stolen.
- **Passwords:** BCrypt. Unknown emails also cost one BCrypt check, so timing does not reveal accounts.
- **Roles:** everyone registers as CUSTOMER. Only an admin grants other roles.

**Alternatives.** RS256 lets other services verify tokens without being able to create them, but we have one service. A JWT refresh token would still need a database row to be revocable, so its extra content buys nothing. Keycloak is what a larger company would use, but the case asks for these endpoints.

**Consequences.** Role changes and revocation take up to 15 minutes to reach an access token. A client that retries a refresh after losing the response must log in again.
