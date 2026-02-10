package uploadapi.controller;


import entity.Job;
import io.micrometer.core.instrument.Counter;
import repository.JobRepository;
import uploadapi.config.UploadApiConfig;
import constant.QueueNames;
import dto.FileDTO;
import job.FileProcessingJobEvent;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;


import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/files")
public class FileUploadController {

    private final S3Client s3Client;
    private final RabbitTemplate rabbitTemplate;
    private final UploadApiConfig config;
    private final JobRepository jobRepository;
    private final MeterRegistry registry;
    private final Counter uploadSuccessCounter;
    private final Counter uploadFailureCounter;
    private final Timer uploadTimer;

    public FileUploadController(S3Client s3Client, RabbitTemplate rabbitTemplate, UploadApiConfig config, JobRepository jobRepository, MeterRegistry registry, Counter uploadSuccessCounter, Counter uploadFailureCounter, Timer uploadTimer) {
        this.s3Client = s3Client;
        this.rabbitTemplate = rabbitTemplate;
        this.config = config;
        this.jobRepository = jobRepository;
        this.registry = registry;
        this.uploadSuccessCounter = uploadSuccessCounter;
        this.uploadFailureCounter = uploadFailureCounter;
        this.uploadTimer = uploadTimer;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileDTO> upload(@RequestParam("file")MultipartFile file) {
        return uploadTimer.record(() -> {
            try {


                if (file.isEmpty()) {
                    return ResponseEntity.badRequest().build();
                }
                UUID jobId = UUID.randomUUID();
                String objectKey = "uploads/" + jobId + "/" + (file.getOriginalFilename() != null ? file
                        .getOriginalFilename() : "unnamed");
                FileDTO dto = new FileDTO();

                try {
                    s3Client.putObject(
                            PutObjectRequest.builder()
                                    .bucket(config.getBucket())
                                    .key(objectKey)
                                    .contentType(file.getContentType() != null ? file.getContentType() : "application/octet-stream")
                                    .build(),
                            RequestBody.fromInputStream(file.getInputStream(), file.getSize())
                    );

                    FileProcessingJobEvent event = new FileProcessingJobEvent(
                            jobId,
                            config.getBucket(),
                            objectKey,
                            file.getOriginalFilename(),
                            file.getContentType(),
                            file.getSize(),
                            Instant.now()
                    );

                    Job job = new Job(jobId, config.getBucket(), objectKey, file.getOriginalFilename(),
                            file.getContentType(), file.getSize());
                    jobRepository.save(job);

                    rabbitTemplate.convertAndSend(QueueNames.FILE_PROCESSING_QUEUE, event);

                    dto.setJobId(jobId.toString());
                    dto.setStatus(FileDTO.JOB_STATUS.PENDING);
                    dto.setOriginalFilename(file.getOriginalFilename());
                    dto.setUploadedAt(Instant.now());
                } catch (IOException e) {
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
                }
                uploadSuccessCounter.increment();
                return ResponseEntity.status(HttpStatus.CREATED).body(dto);
            } catch (Exception e) {
                uploadFailureCounter.increment();
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }
        });
    }
}
