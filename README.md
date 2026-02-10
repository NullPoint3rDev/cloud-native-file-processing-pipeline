# 📦 Cloud-Native File Processing Pipeline

[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.5-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Gradle](https://img.shields.io/badge/Gradle-8.5-02303A?logo=gradle&logoColor=white)](https://gradle.org/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791?logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3-FF6600?logo=rabbitmq&logoColor=white)](https://www.rabbitmq.com/)
[![MinIO](https://img.shields.io/badge/MinIO-S3%20Storage-9AE5A6?logo=minio&logoColor=black)](https://min.io/)
[![Docker](https://img.shields.io/badge/Docker-Ready-2496ED?logo=docker&logoColor=white)](https://www.docker.com/)
[![Prometheus](https://img.shields.io/badge/Prometheus-Metrics-E6522C?logo=prometheus&logoColor=white)](https://prometheus.io/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

**Event-driven file upload and processing** — upload files via REST, process asynchronously with RabbitMQ, store in S3-compatible MinIO, track jobs in PostgreSQL. Images get thumbnails, conversions, and optional text extraction (e.g. from photos via OCR); PDFs get page renders and text extraction. Built for learning and as a reference for cloud-native Java.

---

## ✨ Features

| Feature | Description |
|--------|-------------|
| **REST upload** | Multipart file upload with job creation and S3 (MinIO) storage |
| **Async processing** | RabbitMQ queues for decoupled, scalable worker consumption |
| **Image pipeline** | Thumbnails (200×200), JPEG conversion, content-type detection; text extraction via Apache Tika (metadata/embedded text; OCR from photos if Tesseract is available) |
| **PDF pipeline** | First-page thumbnail, per-page PNG render (150 DPI), text extraction via Apache Tika |
| **Retries & DLQ** | Configurable retries with `x-retry-count`; failed messages to dead-letter queue |
| **Observability** | Micrometer metrics (upload/job counters, duration); Prometheus scrape-ready |
| **Database** | PostgreSQL + Flyway migrations; job status: `PENDING` → `PROCESSING` → `DONE` / `FAILED` |

---

## 🏗️ Architecture

```
                    ┌─────────────────┐
                    │   Upload API    │  REST, Flyway, Actuator
                    │   (port 8080)   │  Prometheus metrics
                    └────────┬────────┘
                             │
              ┌──────────────┼──────────────┐
              ▼              ▼              ▼
       ┌──────────┐   ┌────────────┐   ┌──────────┐
       │ MinIO    │   │  RabbitMQ  │   │PostgreSQL│
       │ (S3 API) │   │ (AMQP)     │   │  (jobs)  │
       └──────────┘   └─────┬──────┘   └──────────┘
                            │
                            ▼
                    ┌───────────────┐
                    │    Worker     │  Listener, no HTTP
                    │  (AMQP only)  │  Thumbnails, PDF, Tika
                    └───────────────┘
```

- **upload-api**: Accepts files, stores in MinIO, writes job to DB, publishes `FileProcessingJobEvent` to RabbitMQ.
- **worker**: Consumes events, downloads from MinIO, runs image/PDF/text processing, uploads results to MinIO, updates job status; retries and DLQ on failure.
- **shared**: DTOs, entities, `FileProcessingJobEvent`, `JobRepository` interface.

---

## 🛠️ Tech Stack

| Layer | Technologies |
|-------|--------------|
| **Language** | Java 21 |
| **Framework** | Spring Boot 3.2 (Web, AMQP, Data JPA, Actuator) |
| **Build** | Gradle 8.5 (Kotlin DSL) |
| **Message broker** | RabbitMQ 3 |
| **Database** | PostgreSQL 16, Flyway |
| **Storage** | MinIO (S3-compatible) |
| **Processing** | Thumbnailator, Apache PDFBox, Apache Tika |
| **Observability** | Micrometer, Prometheus |

---

## 📁 Project Structure

```
cloud-native-file-processing-pipeline/
├── shared/                   # DTOs, entities, events, repository interface
├── upload-api/               # REST API, Flyway, Prometheus metrics
│   └── Dockerfile
├── worker/                   # AMQP listener, image/PDF processing
│   └── Dockerfile
├── docker-compose.yml        # Full stack: Postgres, RabbitMQ, MinIO, API, Worker, Prometheus
├── prometheus.yml            # Scrape config for local run (host)
├── prometheus-docker.yml     # Scrape config for Docker (upload-api:8080)
└── VERIFICATION.md          # Step-by-step verification guide
```

---

## 📋 Prerequisites

- **Java 21**
- **Docker & Docker Compose** (for RabbitMQ, MinIO, PostgreSQL, optional Prometheus)
- **Gradle** (or use `./gradlew`)

---

## 🚀 Quick Start

### Run everything with one command

From the project root, start the full stack (PostgreSQL, RabbitMQ, MinIO, Upload API, Worker, Prometheus). The MinIO bucket `uploads` is created automatically.

```bash
docker compose up -d
```

If you see a BuildKit/gRPC error (e.g. `header key "x-docker-expose-session-sharedkey" contains value with non-printable ASCII`), use the legacy builder:

```bash
DOCKER_BUILDKIT=0 docker compose up -d
```

Wait for the images to build and containers to start (first run may take a few minutes). Then:

- **Upload a file:** `curl -X POST http://localhost:8080/api/files -F "file=@/path/to/image-or-pdf.pdf"`
- **API health:** [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)
- **MinIO Console:** [http://localhost:9001](http://localhost:9001) (minioadmin / minioadmin)
- **RabbitMQ Management:** [http://localhost:15672](http://localhost:15672) (guest / guest)
- **Prometheus:** [http://localhost:9090](http://localhost:9090)

Response includes `jobId` and `jobStatus`. Results appear in MinIO under `uploads/results/<jobId>/` (e.g. `thumb.png`, `extracted.txt`, PDF page images).

---

### Local development (without Docker for apps)

**1. Start infrastructure only**

```bash
docker compose up -d postgres rabbitmq minio minio-init
```

**2. Create MinIO bucket** (if not using minio-init)

Open [http://localhost:9001](http://localhost:9001) (login: `minioadmin` / `minioadmin`) and create a bucket named **`uploads`**.

**3. Run applications**

**Terminal 1 — Upload API:** `./gradlew :upload-api:bootRun`  
**Terminal 2 — Worker:** `./gradlew :worker:bootRun`

**4. Upload a file**

```bash
curl -X POST http://localhost:8080/api/files -F "file=@/path/to/image-or-pdf.pdf"
```

---

## ⚙️ Configuration

| Service | Key locations |
|---------|----------------|
| **upload-api** | `upload-api/src/main/resources/application.yml` (multipart limits, RabbitMQ, datasource, MinIO) |
| **worker** | `worker/src/main/resources/application.yml` (DB, RabbitMQ, MinIO, `app.file-processing.max-retries`) |

Default ports: API **8080**; RabbitMQ **5672** (AMQP), **15672** (management); MinIO **9000** (API), **9001** (console); PostgreSQL **5432**.

---

## 📊 Monitoring (Prometheus)

Upload API exposes **Micrometer** metrics at `/actuator/prometheus`.

- **With full Docker stack** (`docker compose up -d`): Prometheus is already included and scrapes `upload-api:8080`. Open [http://localhost:9090](http://localhost:9090) → **Status → Targets**.

- **Prometheus on host** (apps run locally): use `prometheus.yml` (target `localhost:8080` or `host.docker.internal:8080` if Prometheus runs in Docker). See comments in `prometheus.yml`.

- **Example metrics**: `file_upload_total`, `file_upload_duration_seconds_*`.

---

## 📖 API Overview

| Method | Path | Description |
|--------|------|-------------|
| `POST` | `/api/files` | Upload file (multipart `file`); returns job ID, status, bucket, key, etc. |

Health: `GET /actuator/health`.

---

## 📄 Verification

For a full step-by-step check (infrastructure, upload, worker, queues, MinIO, Prometheus), see **[VERIFICATION.md](VERIFICATION.md)**.

---

## 🔧 Troubleshooting

| Issue | Fix |
|-------|-----|
| Build fails with `x-docker-expose-session-sharedkey` / gRPC non-printable characters (Docker Desktop on macOS) | Run with the legacy builder: `DOCKER_BUILDKIT=0 docker compose up -d` |
| Containers start but API is unreachable | Wait 30–60 s for upload-api to run Flyway and start; check logs: `docker compose logs upload-api` |

---

## 📜 License

This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for details.

---

<p align="center">
  <sub>Built with Spring Boot, RabbitMQ, MinIO, and PostgreSQL</sub>
</p>
