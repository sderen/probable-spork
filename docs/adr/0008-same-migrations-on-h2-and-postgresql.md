# 8. Tests run on H2, and the same tests can run on PostgreSQL

**Status:** accepted

**Context.** The brief asks for H2 tests. The real database is PostgreSQL, and the two lock differently.

**Decision.** Flyway migrations use SQL that both accept, and Hibernate only validates the schema. `mvn test` uses H2. Setting `TEST_DB_URL` runs the same tests on PostgreSQL (see the README).

**Alternative.** Testcontainers would automate the PostgreSQL run, but then every reviewer needs Docker to run the tests.

**Consequence.** PostgreSQL-only features need a second look before use.
