# Support Desk

AI-assisted customer support ticketing application.

Customers raise support tickets, an LLM suggests the **category**, **priority**, **sentiment** and a
**reply draft**, and a support agent reviews and edits the draft before it is sent to the customer.
AI output never reaches a customer without agent approval.

> **Project status:** In development — the ticket backend API, session authentication with role-based
> access control and the React web frontend are complete. AI assistance and retrieval-augmented
> replies are the next milestones.

## Features

- Session-based sign-in with two roles: **CUSTOMER** and **AGENT**
- Customers create tickets and see only their own tickets; agents see the whole queue and reply
- Create, list (newest first, optional status filter) and view support tickets with their comment thread
- Agent replies on an `OPEN` ticket automatically move it to `IN_PROGRESS`
- Enforced ticket status workflow with validation and conflict handling
- Consistent JSON error responses with field-level validation details
- React + TypeScript web UI: login, my tickets, new ticket, agent queue, ticket detail and reply
- Schema managed by Flyway migrations; Hibernate validates entities at startup
- Sample accounts seeded automatically on first start for local development

## Screenshots

| Sign in | My tickets (customer) |
| --- | --- |
| ![Sign in](docs/screenshots/01-login.png) | ![My tickets](docs/screenshots/02-customer-tickets.png) |

| New ticket | Agent queue |
| --- | --- |
| ![New ticket](docs/screenshots/03-new-ticket.png) | ![Agent queue](docs/screenshots/04-agent-queue.png) |

![Ticket detail with agent reply and status actions](docs/screenshots/05-agent-ticket-detail.png)

## Tech stack

| Area | Technology |
| --- | --- |
| Backend | Java 21, Spring Boot 4.2.1, Spring Web MVC, Spring Data JPA, Spring Security, Bean Validation |
| Database | PostgreSQL 17 with pgvector, Flyway migrations |
| Frontend | React 19, TypeScript, Vite (dev server proxies `/api` to the backend) |
| Testing | JUnit 5, Mockito, AssertJ, Spring Boot Test |
| Build | Maven Wrapper, npm |
| Local infrastructure | Docker Compose |

**Planned:** Spring AI for ticket classification, reply drafting and retrieval-augmented suggestions.

## Project structure

```
support-desk/
├─ docker-compose.yml              # PostgreSQL (pgvector) for local development
├─ docs/screenshots/               # UI screenshots used in this README
├─ backend/
│  ├─ pom.xml
│  └─ src/
│     ├─ main/java/com/supportdesk/
│     │  ├─ auth/                  # login/logout, session principal, UserDetailsService
│     │  ├─ common/                # exceptions, global error handler, ApiError
│     │  ├─ config/                # security configuration, sample data seeder
│     │  ├─ ticket/                # entities, repository, service, controller, DTOs, mapper
│     │  └─ user/                  # User, Role, UserRepository
│     ├─ main/resources/
│     │  ├─ application.properties
│     │  └─ db/migration/V1__init_schema.sql
│     └─ test/java/com/supportdesk/
├─ frontend/
│  ├─ package.json
│  ├─ vite.config.ts               # dev proxy /api -> http://localhost:8080
│  └─ src/
│     ├─ api.ts                    # typed fetch client
│     ├─ auth.tsx                  # auth context (current user)
│     ├─ pages/                    # Login, My tickets, New ticket, Ticket detail
│     └─ components/               # layout, status badge
└─ .gitignore
```

## Getting started

**Prerequisites:** Java 21, Node.js 20+ and Docker Desktop.

```powershell
# 1. Start the database (from the project root)
docker compose up -d db

# 2. Start the backend
cd backend
.\mvnw.cmd spring-boot:run      # macOS/Linux: ./mvnw spring-boot:run

# 3. Start the frontend (in a second terminal)
cd frontend
npm install
npm run dev
```

The API is available at `http://localhost:8080` and the web UI at `http://localhost:5173`.
The Vite dev server proxies `/api` to `http://localhost:8080`, so the browser talks to a single origin
and the session cookie works without CORS. If the backend runs on another port, set
`VITE_API_TARGET` (for example `$env:VITE_API_TARGET='http://localhost:8081'`) before `npm run dev`.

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

Their UUIDs are printed in the startup log (`Seeded demo users -> ...`). Sign in with either account
on the login page, or via `POST /api/auth/login`.

> **Note:** The sample credentials are for local development only. The session is kept in an
> `HttpOnly`, `SameSite=Lax` `JSESSIONID` cookie.

> **Timezone note:** The application pins the JVM timezone to UTC so that `TIMESTAMPTZ` values are
> stored and returned consistently regardless of the host machine's timezone.

## API

Base URL: `/api`

### Authentication

| Method | Path | Description | Success |
| --- | --- | --- | --- |
| POST | `/api/auth/login` | Sign in with email + password; starts an HTTP session | 200 |
| GET | `/api/auth/me` | Current signed-in user | 200 |
| POST | `/api/auth/logout` | End the session | 204 |

The session is a `JSESSIONID` cookie (`HttpOnly`, `SameSite=Lax`). The API is JSON-only and is meant to
be called same-origin (the Vite dev server proxies `/api`, so everything is same-origin in development).
Unauthenticated requests receive **401**; signed-in users acting outside their role receive **403**.

### Tickets

| Method | Path | Who | Description | Success |
| --- | --- | --- | --- | --- |
| POST | `/api/tickets` | CUSTOMER | Create a ticket (owner is the signed-in customer) | 201 |
| GET | `/api/tickets?status=OPEN` | Any signed-in user | List tickets (newest first): customers see only their own, agents see all; optional status filter | 200 |
| GET | `/api/tickets/{id}` | Owner or AGENT | Ticket details with comments | 200 |
| POST | `/api/tickets/{id}/comments` | AGENT | Add an agent reply; an `OPEN` ticket becomes `IN_PROGRESS` | 201 |
| PATCH | `/api/tickets/{id}/status` | AGENT | Change ticket status | 200 |

**Authorization rules**

- Customers create tickets, list tickets and view tickets — only their own tickets. Viewing another
  customer's ticket returns **403**.
- Agents see and reply to every ticket and change statuses, but cannot create tickets (**403**).
- Ticket identity always comes from the session; nothing in the request body can override it.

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
BASE=http://localhost:8080/api
COOKIES=cookies.txt

# Sign in as the seeded customer
curl -c $COOKIES -X POST $BASE/auth/login -H "Content-Type: application/json" \
  -d '{"email":"customer@example.com","password":"password123"}'

# Create a ticket (owner comes from the session)
curl -b $COOKIES -X POST $BASE/tickets -H "Content-Type: application/json" -d '{
  "subject": "Cannot reset my password",
  "description": "I clicked forgot password but no email arrives."
}'

# List, filter and view tickets
curl -b $COOKIES $BASE/tickets
curl -b $COOKIES "$BASE/tickets?status=OPEN"
curl -b $COOKIES $BASE/tickets/<ticket-id>

# Sign in as the agent, reply and update status
curl -c $COOKIES -X POST $BASE/auth/login -H "Content-Type: application/json" \
  -d '{"email":"agent@example.com","password":"password123"}'
curl -b $COOKIES -X POST $BASE/tickets/<ticket-id>/comments \
  -H "Content-Type: application/json" -d '{"body":"We are looking into this."}'
curl -b $COOKIES -X PATCH $BASE/tickets/<ticket-id>/status \
  -H "Content-Type: application/json" -d '{"status":"RESOLVED"}'

# Sign out
curl -b $COOKIES -X POST $BASE/auth/logout
```

## Tests

```powershell
cd backend
.\mvnw.cmd test
```

The database container must be running. `TicketServiceTest` and `TicketStatusTest` are pure unit tests
(Mockito, no database required). `SupportDeskApplicationTests` verifies full application context
startup. `AuthAndTicketFlowIntegrationTest` starts the app on a random port and exercises the real HTTP
flow against the database — login/session handling, 401/403 rules, ownership checks, agent replies and
the status workflow — cleaning up the rows it creates. (36 tests in total.)

## Roadmap

- **AI assistance** — Spring AI structured output for category, priority and sentiment; reply draft
  generation; agent review and approval before saving
- **Retrieval-augmented replies** — pgvector embeddings over resolved tickets, with suggested
  replies grounded in past resolutions and sources shown in the UI
- **Deployment and documentation** — Dockerfile, Compose services for app and database, test
  coverage, screenshots and architecture diagram
