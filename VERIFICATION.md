# Pipeline and Prometheus Verification

Step-by-step verification of all functionality: infrastructure, file upload, worker processing, queues, and metrics.

---

## 1. Infrastructure (Docker)

From the project root, start the services:

```bash
cd /Users/stanislavkrasilnikov/Desktop/OpenSourceProjects/сloud-native-file-processing-pipeline
docker compose up -d
```

Verify that the containers are running:

```bash
docker compose ps
```

You should see: `pipeline-rabbitmq`, `pipeline-minio`, `pipeline-postgres`.

---

## 2. Minio Bucket

1. Open Minio Console: http://localhost:9001  
2. Login: `minioadmin`, password: `minioadmin`  
3. Create a bucket named **`uploads`** (Create Bucket → name `uploads`).

Without this bucket, file uploads via the API will fail.

---

## 3. Database

Flyway migrations run on **upload-api** startup. Start upload-api once (step 4) and the `job` table will be created automatically.

---

## 4. Starting the Applications

In **two separate terminals** from the project root:

**Terminal 1 — Upload API (port 8080):**

```bash
./gradlew :upload-api:bootRun
```

Wait for a line like: `Started UploadApiApplication in ...`

**Terminal 2 — Worker:**

```bash
./gradlew :worker:bootRun
```

Wait for: `Started WorkerApplication in ...` (worker has no HTTP port; it only subscribes to RabbitMQ).

Health check for Upload API: http://localhost:8080/actuator/health — expect JSON with `"status":"UP"`.

---

## 5. Pipeline Functionality Check

### 5.1 File Upload

```bash
curl -X POST http://localhost:8080/api/files \
  -F "file=@/path/to/any/image-or-pdf.jpg"
```

Replace with a real file path (image or PDF). The response should include `jobId`, `jobStatus` (e.g. `PENDING`), `originalFilename`, etc.

### 5.2 Job Status

Use the response `jobId` to check status via the DB or via API if such an endpoint exists. In the current implementation the worker updates status in the DB: `PENDING` → `PROCESSING` → `DONE` or `FAILED`.

### 5.3 Minio

- **Original file:** in bucket `uploads`, path `uploads/<jobId>/<filename>`.  
- **Processing result:** in the same bucket, path `results/<jobId>/<filename>` (preview/processed object).

Check: Minio Console → bucket `uploads` → folders `uploads/` and `results/`.

### 5.4 RabbitMQ

- Console: http://localhost:15672 (login/password: `guest`/`guest`).  
- Queues: `file-processing.queue`, `file-processing.dlq`.  
- After upload, a message goes to `file-processing.queue` and the worker consumes it; after retries on error, messages may go to `file-processing.dlq`.

---

## 6. Prometheus

### 6.1 Running Prometheus

From the project root (with `prometheus.yml` in the root):

```bash
docker run --rm -d \
  --name pipeline-prometheus \
  -p 9090:9090 \
  -v "$(pwd)/prometheus.yml:/etc/prometheus/prometheus.yml:ro" \
  prom/prometheus:latest
```

Or with Prometheus installed locally:

```bash
prometheus --config.file=prometheus.yml
```

### 6.2 Configuration

In `prometheus.yml` the **upload-api** job is set to `http://localhost:8080/actuator/prometheus` (or `host.docker.internal:8080` when Prometheus runs in Docker). Upload API must be running (step 4).

### 6.3 Verifying Metric Scraping

1. Open the UI: http://localhost:9090  
2. Status → Targets: target **upload-api** should be **UP**.  
3. Graph (or Explore) tab: example queries:
   - `file_upload_total` — upload counters (success/failure)  
   - `file_upload_duration_seconds_*` — upload duration  

After a few uploads, counter and histogram values should increase. (Worker metrics `file_job_processed_total` are not exported in this setup — the worker has no HTTP server.)

---

## 7. Quick Checklist

| Step | Action | Check |
|------|--------|--------|
| 1 | `docker compose up -d` | `docker compose ps` — 3 containers |
| 2 | Create bucket `uploads` in Minio | http://localhost:9001 |
| 3 | — | Migrations on first upload-api run |
| 4 | `./gradlew :upload-api:bootRun` and `./gradlew :worker:bootRun` | Logs: Started ...; health: 8080 |
| 5 | `curl -X POST .../api/files -F "file=@..."` | Response with `jobId`, status in DB/Minio/RabbitMQ |
| 6 | Run Prometheus with `prometheus.yml` | http://localhost:9090 → Targets UP, queries `file_*` |

After completing all steps, the pipeline (upload → queue → worker → Minio/DB) and upload-api metrics in Prometheus are considered verified.
