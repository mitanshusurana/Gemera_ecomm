# Store API

The REST API behind the storefront and the admin app: Spring Boot 3.2 on Java 21, PostgreSQL through
Hibernate, built with Gradle. Every route is under `/api/v1`.

## Layout

Code lives in `src/main/java/com/jewelry/backend`:

| Package | Holds |
|---|---|
| `controller` | REST endpoints; `Admin*` controllers are staff-only |
| `service` | Business logic (orders, pricing, feeds, leads, notifications, ERP sync) |
| `repository`, `entity`, `specification` | Spring Data JPA repositories, entities and query filters |
| `dto`, `mapper` | Request and response shapes and their mapping |
| `pricing` | Metal-rate and making-charge price calculation |
| `security` | JWT login, staff permissions, the automation key filter |
| `config` | Start-up wiring, including `SchemaPatches` for column changes Hibernate cannot make |

The schema is managed by Hibernate (`ddl-auto=update`); there is no migration tool.

## Build and test

```bash
docker build -t store-api .    # runs the test suite, then packages the jar
```

The image build is the test gate: `gradle test bootJar` runs inside it, and the tests need no database
(H2 under the `test` profile) and no network. Pull requests run the same build in
`.github/workflows/pr-checks.yml`.

## Configuration

Settings come from environment variables read in `src/main/resources/application.yml`. The full list, with
comments, is in `.env.backend.example` at the repository root. Health check: `GET /actuator/health`.
