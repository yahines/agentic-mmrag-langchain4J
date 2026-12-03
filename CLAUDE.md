# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

This is a learning/training project exploring **agentic multimodal RAG** using **LangChain4J** with Java 21. It consists of three parts:

- **Root module** (`pom.xml` / `src/`) — the future agentic RAG service (currently a placeholder `Main.java`). The planned dependencies are staged in `deps.xml` and configuration in `apps.properties`.
- **`transaction-service/`** — Spring Boot 3.4.2 microservice with an AI agent (GPT-4o streaming via LangChain4J).
- **`agentic-ui/`** — Angular 17 frontend that consumes the transaction-service API and streams AI responses.

## Environment

```
OPENAI_API_KEY=<your key>
```

## Commands

### Transaction Service (Spring Boot)
```powershell
cd transaction-service
./mvnw spring-boot:run          # starts on port 8090
./mvnw test                     # run all tests
./mvnw test -Dtest=ClassName    # run a single test class
./mvnw clean package            # build JAR
```
H2 console available at `http://localhost:8090/h2-console` when running (JDBC URL: `jdbc:h2:mem:transactions-db`).

### Angular UI
```powershell
cd agentic-ui
npm install                     # first time only
npm start                       # dev server at http://localhost:4200
npm test                        # Karma/Jasmine unit tests
npm run build                   # production build to dist/
```

### Root Agentic Module
```powershell
mvn compile
mvn exec:java -Dexec.mainClass="nesrine_dev.Main"
```

## Architecture

### Transaction Service (`transaction-service/`)

**Data model**
- Entity `Transaction`: `id`, `date`, `accountId`, `amount`, `type` (enum), `status` (enum)
- Enums: `TransactionType`, `TransactionStatus`
- Seeded at startup: 18 transactions (3 accounts × 2 types × 3 each), all `PENDING`

**REST API**
| Endpoint                      | Role                               |
|-------------------------------|------------------------------------|
| `GET /transactions`           | returns all transactions           |
| `GET /askAssistant?query=...` | SSE streaming response from GPT-4o |

**AI (LangChain4J)**
- `TransactionAIAgent` — `@AiService` interface, `Flux<String> chat(String)` (reactive streaming)
- `AIAssistantController` — exposes the agent as SSE via `Flux<String>`
- Model: **GPT-4o** via `OPENAI_API_KEY` (chat + streaming both configured)
- H2 in-memory by default; PostgreSQL block commented out in `application.properties`
- `TransactionRepository` has two custom finders: `findByAccountId` and `findByStatus`
- Switching to PostgreSQL: uncomment the datasource block in `application.properties`

### Angular UI (`agentic-ui/`)

**Components**
- `NavBarComponent` — navigation bar
- `TransactionsComponent` — fetches and displays transaction list (`GET /transactions`)
- `ChatUiComponent` — text input + "Ask Agent" button, consumes SSE, renders response as **Markdown** (`ngx-markdown`)

**Config**
- `provideHttpClient()` + `provideMarkdown()` in `app.config.ts`
- Route `/transactions` → `TransactionsComponent`
- Bootstrap 5 + Bootstrap Icons

### Root Module (`src/`)
- `Main.java` — empty placeholder, nothing implemented yet.

### Planned Agentic RAG Service (root module)
The `deps.xml` lists the LangChain4J stack to be added to `pom.xml`:
- `langchain4j-open-ai-spring-boot-starter` — GPT-4o chat + streaming via `apps.properties`
- `langchain4j-embeddings-all-minilm-l6-v2` — local embedding model (no API key needed)
- `langchain4j-pgvector` — pgvector vector store (requires PostgreSQL)
- `langchain4j-document-parser-apache-pdfbox` — PDF ingestion for multimodal RAG
- `langchain4j-reactor` — reactive/streaming support

The `apps.properties` configures the OpenAI models and has a commented-out PostgreSQL datasource block for when pgvector is wired up.
