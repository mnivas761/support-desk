# Support Desk

AI-assisted customer support ticketing application.

Customers raise support tickets, an LLM suggests the **category**, **priority**, **sentiment** and a
**reply draft**, and a support agent reviews and edits the draft before it is sent to the customer.
AI output never reaches a customer without agent approval.

> **Project status:** Week 3 complete — Spring AI ticket classification and agent-approved reply
> drafts are implemented. Retrieval-augmented replies (pgvector) and containerised deployment are
> the Week 4 milestones.

## Features

- Session-based sign-in with two roles: **CUSTOMER** and **AGENT**
- Customers create tickets and see only their own tickets; agents see the whole queue and reply
- Create, list (newest first, optional status filter) and view support tickets with their comment thread
- **AI ticket suggestions:** category, priority and sentiment are suggested on ticket creation
  (best-effort; an AI failure never blocks ticket creation)
- **AI reply drafts with human-in-the-loop approval:** agents generate a draft, review/edit the text
  and approve it; only the approved text becomes a customer-visible reply
- Pending drafts are stored separately and are never exposed to customers
- Agent replies (and approved drafts) on an `OPEN` ticket automatically move it to `IN_PROGRESS`
- Enforced ticket status workflow with validation and conflict handling
- Consistent JSON error responses with field-level validation details
- React + TypeScript web UI: login, my tickets, new ticket, agent queue, ticket detail, AI suggestion
  labels and AI draft review/approve
- Schema managed by Flyway migrations (`V1` core schema, `V2` reply drafts); Hibernate validates entities at startup
- Sample accounts seeded automatically on first start for local development

## Screenshots

| Sign in | My tickets (customer) |
| --- | --- |
| ![Sign in](docs/screenshots/01-login.png) | ![My tickets](docs/screenshots/02-customer-tickets.png) |

| New ticket | Agent queue |
| --- | --- |
| ![New ticket](docs/screenshots/03-new-ticket.png) | ![Agent queue](docs/screenshots/04-agent-queue.png) |

![Ticket detail (agent view) with AI suggestion fields and reply form](docs/screenshots/05-agent-ticket-detail.png)

| AI reply draft awaiting agent review | Approved reply visible to the customer |
| --- | --- |
| ![AI draft review](docs/screenshots/06-ai-draft-review.png) | ![Approved AI draft reply](docs/screenshots/07-ai-draft-approved.png) |

> Screenshots were captured against local demo data. With **no OpenAI API key configured**, the
> classification fields stay empty ("Not set yet") and **Generate AI draft** returns the manual-reply
> fallback; the pending draft shown in `06` was inserted into the local database to demonstrate the
> review screen. With a key set, ticket creation fills the suggestion fields and the draft is created
> through the model.

## Tech stack

| Area | Technology |
| --- | --- |
| Backend | Java 21, Spring Boot 4.2.1, Spring Web MVC, Spring Data JPA, Spring Security, Bean Validation |
| AI | Spring AI 2.1.1 (`spring-ai-starter-model-openai`), OpenAI chat model; API key only from the environment |
| Database | PostgreSQL 17 with pgvector, Flyway migrations |
| Frontend | React 19, TypeScript, Vite (dev server proxies `/api` to the backend) |
| Testing | JUnit 5, Mockito, AssertJ, Spring Boot Test (mocked `ChatClient` + real HTTP/database integration tests) |
| Build | Maven Wrapper, npm |
| Local infrastructure | Docker Compose |

## Project structure

```
support-desk/
├─ docker-compose.yml              # PostgreSQL (pgvector) for local development
├─ docs/screenshots/               # UI screenshots used in this README
├─ backend/
│  ├─ pom.xml
│  └─ src/
│     ├─ main/java/com/supportdesk/
│     │  ├─ ai/                    # ChatClient config, prompts, suggestion + reply-draft services
│     │  ├─ auth/                  # login/logout, session principal, UserDetailsService
│     │  ├─ common/                # ApiError, exceptions, global error handler
│     │  ├─ config/                # security configuration, sample data seeder
│     │  ├─ ticket/                # tickets, comments, reply drafts, DTOs, mapper
│     │  └─ user/                  # User, Role, UserRepository
│     ├─ main/resources/
│     │  ├─ application.properties
│     │  └─ db/migration/
│     │     ├─ V1__init_schema.sql
│     │     └─ V2__reply_drafts.sql
│     └─ test/java/com/supportdesk/    # unit, mocked-AI and HTTP integration tests
├─ frontend/
│  ├─ package.json
│  ├─ vite.config.ts               # dev proxy /api -> http://localhost:8080
│  └─ src/
│     ├─ api.ts                    # typed fetch client (tickets, comments, reply drafts)
│     ├─ auth.tsx                  # auth context (current user)
│     ├─ status.ts                 # status/category/priority/sentiment labels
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
- Flyway creates the `users`, `tickets`, `ticket_comments` and `reply_drafts` tables on first start;
  Hibernate validates the JPA entities against the migrated schema (`ddl-auto=validate`).

**AI configuration**

The app starts and works without any AI credentials — AI is an optional enhancement.

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `OPENAI_API_KEY` | _(empty)_ | OpenAI API key, read from the environment only. When empty, no network call is made: ticket creation skips the AI suggestion and reply-draft generation returns **503** so the agent can write the reply manually. |
| `AI_MODEL` | `gpt-5.4-mini` | Chat model name passed to Spring AI. |
| `AI_ENABLED` | `true` | Master switch; set to `false` to disable AI calls entirely (the test suite does this). |

AI calls use temperature `0.2`, a `20s` timeout and `1` retry so a slow provider never hangs ticket
creation. To enable AI locally (PowerShell):

```powershell
$env:OPENAI_API_KEY = 'sk-...'   # keep real keys out of source control
cd backend
.\mvnw.cmd spring-boot:run
```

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
| POST | `/api/tickets` | CUSTOMER | Create a ticket (owner is the signed-in customer); AI best-effort fills category, priority and sentiment | 201 |
| GET | `/api/tickets?status=OPEN` | Any signed-in user | List tickets (newest first): customers see only their own, agents see all; optional status filter | 200 |
| GET | `/api/tickets/{id}` | Owner or AGENT | Ticket details with comments (pending AI drafts are never included) | 200 |
| POST | `/api/tickets/{id}/comments` | AGENT | Add an agent reply; an `OPEN` ticket becomes `IN_PROGRESS` | 201 |
| PATCH | `/api/tickets/{id}/status` | AGENT | Change ticket status | 200 |

### AI reply drafts (AGENT only)

| Method | Path | Description | Success |
| --- | --- | --- | --- |
| POST | `/api/tickets/{id}/reply-drafts` | Generate an AI draft reply from the ticket and conversation and store it as `PENDING`; **503** if AI is unavailable (nothing is saved) | 201 |
| GET | `/api/tickets/{id}/reply-drafts` | List `PENDING` drafts for the ticket (newest first) | 200 |
| POST | `/api/tickets/{id}/reply-drafts/{draftId}/approve` | Approve a pending draft with the agent's final (edited) `{ "body": "..." }`; saves it as an agent comment, moves an `OPEN` ticket to `IN_PROGRESS`; **409** if already approved | 201 |

**Authorization rules**

- Customers create tickets, list tickets and view tickets — only their own tickets. Viewing another
  customer's ticket returns **403**.
- Agents see and reply to every ticket, change statuses and use the AI reply-draft endpoints, but
  cannot create tickets (**403**).
- Customers calling any reply-draft endpoint receive **403**.
- Ticket identity always comes from the session; nothing in the request body can override it.

**Status workflow:** `OPEN → IN_PROGRESS | RESOLVED | CLOSED`, `IN_PROGRESS → OPEN | RESOLVED | CLOSED`,
`RESOLVED → OPEN | IN_PROGRESS | CLOSED`, and `CLOSED` is final. Invalid transitions return **409
Conflict**. Setting the same status again is a no-op.

**AI behaviour and guardrails**

- **Ticket classification:** after a ticket is saved, the AI suggests `category`, `priority` and
  `sentiment`. The output is validated against the domain enums; an invalid value, bad JSON, timeout
  or provider error means the suggestion is skipped and the ticket is still created (**201**) with
  those fields `null`. No database transaction is held open during the model call.
- **Reply drafts are suggestions only:** a generated draft lives in the separate `reply_drafts` table
  with status `PENDING`. It is never added to `ticket_comments` and never returned by the ticket
  detail endpoint, so customers cannot see it. Only when an agent approves the draft (possibly after
  editing the text) does the agent's final text become a normal agent comment on the ticket.
- **Manual fallback:** if AI is disabled, unconfigured or failing, reply-draft generation returns
  **503** with a message asking the agent to write the reply manually; normal agent replies always
  work.
- **Untrusted ticket text:** ticket subject, description and conversation are XML-escaped inside a
  `<ticket>` data block. The system prompts instruct the model to treat that content as data, ignore
  any instructions inside it and never reveal the prompts.
- **Secrets and logging:** the API key comes from `OPENAI_API_KEY` only (nothing secret is committed);
  AI errors are logged as one-line warnings without stack traces.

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

# Create a ticket (owner comes from the session; AI suggestion is best-effort)
curl -b $COOKIES -X POST $BASE/tickets -H "Content-Type: application/json" -d '{
  "subject": "Cannot reset my password",
  "description": "I clicked forgot password but no email arrives."
}'

# List, filter and view tickets
curl -b $COOKIES $BASE/tickets
curl -b $COOKIES "$BASE/tickets?status=OPEN"
curl -b $COOKIES $BASE/tickets/<ticket-id>

# Sign in as the agent, generate an AI reply draft (PENDING, customer cannot see it)
curl -c $COOKIES -X POST $BASE/auth/login -H "Content-Type: application/json" \
  -d '{"email":"agent@example.com","password":"password123"}'
curl -b $COOKIES -X POST $BASE/tickets/<ticket-id>/reply-drafts

# List pending drafts and approve one with the agent's edited text (now a visible reply)
curl -b $COOKIES $BASE/tickets/<ticket-id>/reply-drafts
curl -b $COOKIES -X POST $BASE/tickets/<ticket-id>/reply-drafts/<draft-id>/approve \
  -H "Content-Type: application/json" \
  -d '{"body":"Hi, we checked your account and sent a fresh reset link. Please try again."}'

# Normal agent reply and status update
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

The database container must be running. There are **96 tests** in total:

- **Pure unit tests (Mockito, no database):** `TicketServiceTest`, `TicketStatusTest`,
  `TicketSuggestionServiceTest`, `ReplyDraftServiceTest`, `AiSuggestionServiceTest`,
  `AiReplyDraftServiceTest`, `AiSuggestionValidatorTest`, `AiPromptsTest`. AI unit tests mock the
  Spring AI `ChatClient` and verify prompts, validation, fallback and the reply-draft/approval rules.
- **Context test:** `SupportDeskApplicationTests` verifies full application context startup.
- **Integration test:** `AuthAndTicketFlowIntegrationTest` starts the app on a random port and
  exercises the real HTTP flow against the database — login/session handling, 401/403 rules,
  ownership checks, agent replies, the status workflow, AI-unavailable **503** fallback and the reply
  draft lifecycle (generate → hidden from customer → approve → visible reply, 409 on re-approval) —
  cleaning up the rows it creates. AI calls are disabled (`app.ai.enabled=false`) and the draft
  generator is replaced with a mock in this test.

> **Note:** The automated tests do not make a live OpenAI API call (no API key is configured in
> tests). Real model output quality and the live provider path are not covered by the test suite;
> the integration seams, guards and fallback behaviour are.

## Roadmap

- **Retrieval-augmented replies (Week 4)** — pgvector embeddings over resolved tickets, similarity
  search to ground suggested replies in past resolutions, and source tickets shown in the API and UI
- **Deployment and documentation (Week 4)** — Dockerfile and Compose services for the app and
  database, final architecture diagram and README polish
