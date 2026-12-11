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

## Docker

### Fichiers
- `docker-compose.yml` — pgvector + transaction-service (réseau `agentic-rag-chatbot-net`)
- `docker-compose-pgvector.yml` — pgvector seul (pour développement local)
- `transaction-service/Dockerfile` — image Spring Boot basée sur `eclipse-temurin:21-jre-alpine`

### Configuration requise
Créer un fichier `.env` à la racine :
```
OPENAI_API_KEY=sk-your-api-key-here
```

### Lancer pgvector seul
```powershell
docker compose -f docker-compose-pgvector.yml up -d
```

### Lancer la stack complète (pgvector + transaction-service)
```powershell
# 1. Builder le JAR
cd transaction-service
./mvnw clean package -DskipTests

# 2. Lancer les deux services
cd ..
docker compose up --build
```

### Dockerfile multi-stage (build automatique du JAR)

Pour éviter de lancer `mvnw clean package` manuellement, utiliser un Dockerfile multi-stage :

```dockerfile
# Stage 1 : build du JAR
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn clean package -DskipTests

# Stage 2 : image finale légère
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=builder /build/target/transaction-service-*.jar app.jar
EXPOSE 8090
ENTRYPOINT ["java", "-jar", "app.jar"]
```

`docker compose up --build` fait alors tout en une seule commande :

| Étape | Outil | Ce qui se passe |
|---|---|---|
| `compile` | Maven (stage 1) | Compile les `.java` → `.class` |
| `package` | Maven (stage 1) | Package les `.class` → `.jar` |
| `image` | Docker (stage 2) | Copie le `.jar` dans une image légère Alpine |
| `run` | Docker Compose | Lance les conteneurs pgvector + transaction-service |

### Builder l'image seule
```powershell
cd transaction-service
docker build -t transaction-service .
```

### Lancer un conteneur depuis l'image
```powershell
docker run -p 8090:8090 -e OPENAI_API_KEY=sk-... transaction-service
```

### Flux complet
```
Dockerfile
    ↓  docker build
Image (transaction-service:latest)
    ↓  docker run / docker compose up
Conteneur (transaction-service)
```

### Commandes utiles
```powershell
docker images                        # lister les images
docker ps                            # conteneurs actifs
docker logs transaction-service      # logs du service
docker compose down                  # arrêter les services
docker compose down -v               # arrêter + supprimer les volumes
```

### pgvector
- Container : `mmragdb`
- Base : `agenticRagDb`, user : `admin`, password : `1234`
- Port : `5432`
- Volume persistant : `agentic_rag_chatbot_data`
- Dans le réseau Docker, l'URL JDBC est : `jdbc:postgresql://mmragdb:5432/agenticRagDb`

### Adminer — Interface web pour PostgreSQL

Adminer est un outil d'administration de base de données accessible depuis le navigateur, ajouté au `docker-compose.yml`.

**Lancer Adminer seul (si pgvector tourne déjà)**
```powershell
docker compose up adminer -d
```

**Accès** : http://localhost:8080

**Identifiants de connexion :**

| Champ | Valeur |
|---|---|
| Système | PostgreSQL |
| Serveur | `mmragdb` |
| Utilisateur | `admin` |
| Mot de passe | `1234` |
| Base de données | `agenticRagDb` |

> Le serveur doit être `mmragdb` (nom du container) et non `localhost`, car Adminer communique à l'intérieur du réseau Docker `agentic-rag-chatbot-net`.

**Configuration dans `docker-compose.yml` :**
```yaml
adminer:
  container_name: adminer
  image: adminer:latest
  ports:
    - '8080:8080'
  networks:
    - agentic-rag-chatbot-net
  depends_on:
    - pgvector
```

## Problème & Solution — Double connexion PostgreSQL

### Contexte de l'erreur

Au démarrage du conteneur `transaction-service`, l'erreur suivante apparaît :

```
Caused by: org.postgresql.util.PSQLException: Connection to localhost:5432 refused
at PgVectorEmbeddingStore.initTable(AIConfig.java:47)
```

**Cause :** il existe deux connexions PostgreSQL distinctes dans l'application :

| Connexion | Configurée par | Utilisée pour |
|---|---|---|
| `SPRING_DATASOURCE_URL` | Spring Boot (auto-config) | Entité `Transaction` (JPA/Hibernate) |
| `PgVectorEmbeddingStore.builder().host(...)` | LangChain4J (manuel dans `AIConfig.java`) | Stockage des embeddings |

`SPRING_DATASOURCE_URL` est lue automatiquement par Spring Boot pour JPA/Hibernate, mais `PgVectorEmbeddingStore` est construit manuellement avec son propre `host` hardcodé à `localhost` — il ne lit pas `SPRING_DATASOURCE_URL`.

### Fix intermédiaire appliqué (configuration actuelle)

En attendant la solution propre, un `@Value` a été ajouté dans `AIConfig.java` pour rendre le host configurable :

```java
@Value("${pgvector.host:localhost}")
private String pgvectorHost;
```

Et dans `docker-compose.yml` :
```yaml
- PGVECTOR_HOST=mmragdb
```

| Contexte | Valeur de `pgvector.host` |
|---|---|
| Local (`mvnw spring-boot:run`) | `localhost` (valeur par défaut) |
| Docker Compose | `mmragdb` (via `PGVECTOR_HOST`) |

### Solution propre — Réutiliser le bean DataSource de Spring

Passer le bean `DataSource` directement à `PgVectorEmbeddingStore` :

```java
@Bean
EmbeddingStore<TextSegment> embeddingStore(EmbeddingModel embeddingModel, DataSource dataSource) {
    return PgVectorEmbeddingStore.builder()
            .datasource(dataSource)   // réutilise la connexion Spring
            .table("data_vs")
            .dimension(embeddingModel.dimension())
            .dropTableFirst(true)
            .build();
}
```

| | Approche actuelle (`host` hardcodé) | Approche `DataSource` |
|---|---|---|
| Config connexion | Dupliquée (Spring + AIConfig) | Une seule (`SPRING_DATASOURCE_URL`) |
| Variable Docker | `PGVECTOR_HOST` + `SPRING_DATASOURCE_URL` | `SPRING_DATASOURCE_URL` suffit |
| Maintenance | 2 endroits à modifier | 1 seul endroit |
| Spring Boot idiomatique | ❌ | ✅ |

## RAG — Chunking Strategy

Valeurs recommandées pour `DocumentSplitters.recursive(chunkSize, overlap, tokenizer)` :

| Document | Chunk size | Overlap |
|---|---|---|
| CV / fiche courte | 300–500 | 50 |
| Rapport / PDF dense | 800–1200 | 100–150 |
| Documentation technique | 500–800 | 80–100 |

Règle générale : un chunk doit contenir **une idée complète**. Des chunks trop petits (< 200 tokens) perdent leur contexte sémantique et dégradent la qualité du retrieval. L'overlap doit toujours être inférieur au chunk size.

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

**Multimodal RAG — pipeline `loadDataIntoVectorStore` (`AIConfig.java`)**

Traite un PDF page par page avec deux passes :

| Passe | Contenu | Stratégie |
|---|---|---|
| TEXTE | texte brut de la page | splitter récursif (500 tokens, overlap 50) → embed → pgvector |
| IMAGES | XObjects de la page | rendu PNG → base64 → description GPT-4o vision → embed → pgvector |

- Le texte est ingéré **page par page** (évite de tout garder en mémoire).
- Les descriptions d'images sont **batch-ingérées** après la boucle : un seul appel au vector store pour toutes les images, au lieu d'un appel par image — réduit les round-trips réseau vers pgvector.
- Metadata `page` + `type` (`text` ou `image`) attachée à chaque chunk pour citer la source lors de la retrieval.
- `getInputStream()` utilisé à la place de `getFile()` : fonctionne dans un JAR Spring Boot (`getFile()` échoue quand la ressource est bundlée).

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

## TODO

- [ ] **Add document dynamically to RAG** — expose an endpoint (e.g. `POST /documents`) that accepts a file upload, runs it through the multimodal ingestion pipeline (`loadDataIntoVectorStore`), and stores it in pgvector without restarting the app.