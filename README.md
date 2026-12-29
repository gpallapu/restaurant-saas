# Restaurant Billing SaaS API

A multi-tenant backend service for restaurant order management, billing, and payment tracking. Built with **Java 25** and **Spring Boot 4**, focusing on explicit SQL control, schema versioning, and clean RESTful design.

---

## Tech Stack

* **Language & Framework:** Java 25, Spring Boot 4
* **Database & Migrations:** PostgreSQL 16 (Docker), Flyway
* **Data Access:** Spring `JdbcClient` (Raw SQL) — *JPA and classic JDBC implementations retained in the codebase for performance and boilerplate comparison*
* **Testing:** JUnit 5, Spring MockMvc
* **API Documentation:** `springdoc-openapi` 3.x (Swagger UI)
* **Build & Tooling:** Maven Wrapper (`./mvnw`), Docker Compose

---

## Architecture & Engineering Highlights

* **Multi-Tenant SaaS Design:** Isolates restaurant tenant data at the database and API layer to support multiple independent outlets on a single deployment.
* **Explicit Data Access (`JdbcClient`):** Uses Spring's fluent `JdbcClient` for predictable query execution and zero ORM overhead, alongside reference implementations in JPA and raw JDBC to benchmark maintainability and query control.
* **Version-Controlled Schema:** All database tables, indexes, and constraints are managed deterministically via **Flyway** migrations.
* **Integration-Tested Endpoints:** Controller and service flows are verified end-to-end using **JUnit 5** and **MockMvc**, ensuring strict HTTP status semantics (e.g., proper `404` / `400` / `409` error handling).

```mermaid
flowchart LR
    Client[POS / Web Client] --> API[Spring Boot 4 REST API]
    API --> Auth[Tenant & Auth Context]
    Auth --> Service[Billing & Order Service]
    Service --> JDBC[JdbcClient / SQL Layer]
    JDBC --> DB[(PostgreSQL 16)]
    Flyway[Flyway Migrations] -.-> DB
```

---

## Getting Started

### Prerequisites
* **Java 25** SDK installed
* **Docker** & **Docker Compose** running locally

### 1. Clone the repository
```bash
git clone https://github.com<your-username>/<your-repo-name>.git
cd <your-repo-name>
```

### 2. Start PostgreSQL via Docker
```bash
docker compose up -d
```

### 3. Run the application
Flyway will automatically apply all database migrations on startup:
```bash
./mvnw spring-boot:run
```

### 4. Run the test suite
```bash
./mvnw test
```

---

## API Documentation (Swagger UI)

Once the application is running, explore and test all endpoints interactively via Swagger UI:

* **Swagger UI:** `http://localhost:8080/swagger-ui.html`
* **OpenAPI Spec (JSON):** `http://localhost:8080/v3/api-docs`

---

## Repository About & Topics (Suggested)

* **Description:** `Multi-tenant Restaurant Billing SaaS backend built with Java 25, Spring Boot 4, PostgreSQL 16, JdbcClient, and Flyway.`
* **Topics:** `java-25` `spring-boot` `postgresql` `jdbc` `flyway` `saas` `rest-api` `swagger-ui`
