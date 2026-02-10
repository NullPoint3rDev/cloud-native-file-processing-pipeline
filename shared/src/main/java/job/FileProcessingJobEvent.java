package job;

import java.time.Instant;
import java.util.UUID;

public record FileProcessingJobEvent(
        UUID jobId,
        String bucket,
        String objectKey,
        String originalFilename,
        String contentType,
        long contentLength,
        Instant createdAt) {
}
