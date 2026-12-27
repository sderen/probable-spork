# 7. Audit rows are saved with the change they describe

**Status:** accepted

**Decision.** Services call `AuditService.record`, which refuses to run outside a transaction. A change and its audit row are saved together or not at all. Failed logins and refresh token reuse are kept although the request fails.

**Alternatives.** An aspect or JPA listener hides the call and only knows that a row changed, not what the user meant. Writing asynchronously can lose rows.

**Consequence.** One extra insert per change. Audit rows have no foreign keys, so they outlive deleted events.
