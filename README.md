# Support Desk

AI-assisted customer support ticketing application.

Customers raise support tickets, an LLM suggests the **category**, **priority**, **sentiment** and a
**reply draft**, and a support agent reviews and edits the draft before it is sent to the customer.
AI output never reaches a customer without agent approval.

> **Project status:** In development — the ticket backend API is complete. Authentication, the web
> frontend, AI assistance and retrieval-augmented replies are the next milestones.

## Features

- Create, list (newest first, optional status filter) and view support tickets with their comment thread
- Enforced ticket status workflow with validation and conflict handling
- Consistent JSON error responses with field-level validation details
- Schema managed by Flyway migrations; Hibernate validates entities at startup
- Sample accounts seeded automatically on first start for local development

## Tech stack

| Area | Technology |
| --- | --- |
| Backend | Java 21, Spring Boot 4.2.1, Spring Web MVC, Spring Data JPA, Spring Security, Bean Validation |
| Database | PostgreSQL 17 with pgvector, Flyway migrations |
| Testing | JUnit 5, Mockito, AssertJ, Spring Boot Test |
| Build | Maven Wrapper |
| Local infrastructure | Docker Compose |

**Planned:** React + TypeScript + Vite frontend; Spring AI for ticket classification, reply
drafting and retrieval-augmented suggestions.

## Project structure

```
support-desk/
├─ docker-compose.yml              # PostgreSQL (pgvector) for local development
├─ backend/
│  ├─ pom.xml
│  └─ src/
│     ├─ main/java/com/supportdesk/
│     │  ├─ common/                # exceptions, global error handler, ApiError
│     │  ├─ config/                # security configuration, sample data seeder
│     │  ├─ ticket/                # entities, repository, service, controller, DTOs, mapper
│     │  └─ user/                  # User, Role, UserRepository
│     ├─ main/resources/
│     │  ├─ application.properties
│     │  └─ db/migration/V1__init_schema.sql
│     └─ test/java/com/supportdesk/
└─ .gitignore
```

## Getting started

**Prerequisites:** Java 21 and Docker Desktop.

```powershell
# 1. Start the database (from the project root)
docker compose up -d db

# 2. Start the backend
cd backend
.\mvnw.cmd spring-boot:run      # macOS/Linux: ./mvnw spring-boot:run
```

The API is available at `http://localhost:8080`.

**Configuration**

- The database is exposed on host port `5433` to avoid conflicts with a local PostgreSQL instance
  running on the default `5432`. Override with the `DB_URL` environment variable if needed.
- If port `8080` is busy, set `SERVER_PORT` (for example `$env:SERVER_PORT=8081` in PowerShell)
  before starting the application.
- Flyway creates the `users`, `tickets` and `ticket_comments` tables on first start; Hibernate
  validates the JPA entities against the migrated schema (`ddl-auto=validate`).

### Sample data

On first start, when the `users` table is empty and `app.seed-demo-data=true`, two local
development accounts are created:

| Role | Email | Password |
| --- | --- | --- |
| CUSTOMER | customer@example.com | password123 |
| AGENT | agent@example.com | password123 |

Their UUIDs are printed in the startup log (`Seeded demo users -> ...`). Use the **CUSTOMER** id as
`customerId` when creating a ticket.

> **Note:** Authentication and role-based authorization are part of the upcoming milestone, so the
> ticket endpoints are currently open for local testing. The sample credentials are for local
> development only.

> **Timezone note:** The application pins the JVM timezone to UTC so that `TIMESTAMPTZ` values are
> stored and returned consistently regardless of the host machine's timezone.

## API

Base URL: `/api/tickets`

| Method | Path | Description | Success |
| --- | --- | --- | --- |
| POST | `/api/tickets` | Create a ticket | 201 |
| GET | `/api/tickets?status=OPEN` | List tickets (newest first), optional status filter | 200 |
| GET | `/api/tickets/{id}` | Ticket details with comments | 200 |
| PATCH | `/api/tickets/{id}/status` | Change ticket status | 200 |

**Status workflow:** `OPEN → IN_PROGRESS | RESOLVED | CLOSED`, `IN_PROGRESS → OPEN | RESOLVED | CLOSED`,
`RESOLVED → OPEN | IN_PROGRESS | CLOSED`, and `CLOSED` is final. Invalid transitions return **409
Conflict**. Setting the same status again is a no-op.

`category`, `priority` and `sentiment` are stored on each ticket and will be populated automatically
by the AI suggestion pipeline; until then they remain optional fields.

**Error responses** share a single shape (see `common/ApiError.java`):

```json
{
  "timestamp": "2026-12-18T16:32:03.659429500Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/tickets",
  "fieldErrors": { "subject": "subject is required" }
}
```

### Example requests

```bash
BASE=http://localhost:8080/api/tickets
CUSTOMER_ID=<customer id from the startup log>

# Create a ticket
curl -X POST $BASE -H "Content-Type: application/json" -d '{
  "customerId": "'$CUSTOMER_ID'",
  "subject": "Cannot reset my password",
  "description": "I clicked forgot password but no email arrives."
}'

# List, filter and view tickets
curl $BASE
curl "$BASE?status=OPEN"
curl $BASE/<ticket-id>

# Update ticket status
curl -X PATCH $BASE/<ticket-id>/status -H "Content-Type: application/json" -d '{"status":"IN_PROGRESS"}'
```

## Tests

```powershell
cd backend
.\mvnw.cmd test
```

The database container must be running. `SupportDeskApplicationTests` verifies full application
context startup; `TicketServiceTest` and `TicketStatusTest` are pure unit tests (Mockito, no database
required).

## Roadmap

- **Authentication and authorization** — sign-in, CUSTOMER/AGENT roles and ticket ownership rules
- **Web frontend** — React + TypeScript + Vite screens: login, my tickets, create ticket, agent
  queue, ticket detail and reply
- **AI assistance** — Spring AI structured output for category, priority and sentiment; reply draft
  generation; agent review and approval before saving
- **Retrieval-augmented replies** — pgvector embeddings over resolved tickets, with suggested
  replies grounded in past resolutions and sources shown in the UI
- **Deployment and documentation** — Dockerfile, Compose services for app and database, test
  coverage, screenshots and architecture diagram
