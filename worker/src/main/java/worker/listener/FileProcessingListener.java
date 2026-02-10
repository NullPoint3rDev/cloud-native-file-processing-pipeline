package worker.listener;

import constant.QueueNames;
import entity.Job;
import io.micrometer.core.instrument.Counter;
import job.FileProcessingJobEvent;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import repository.JobRepository;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import net.coobird.thumbnailator.Thumbnails;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.tika.Tika;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

@Component
public class FileProcessingListener {

    private final S3Client s3Client;
    private final Tika tika = new Tika();
    private final JobRepository jobRepository;
    private final RabbitTemplate rabbitTemplate;
    private final MeterRegistry registry;
    private final Counter jobSuccessCounter;
    private final Counter jobFailureCounter;
    private final Timer jobProcessingTimer;


    @Value("${app.file-processing.max-retries:3}")
    private int maxRetries;

    public FileProcessingListener(S3Client s3Client, JobRepository jobRepository1, RabbitTemplate rabbitTemplate, MeterRegistry registry, Counter jobSuccessCounter, Counter jobFailureCounter, Timer jobProcessingTimer) {
        this.s3Client = s3Client;
        this.jobRepository = jobRepository1;
        this.rabbitTemplate = rabbitTemplate;
        this.registry = registry;
        this.jobSuccessCounter = jobSuccessCounter;
        this.jobFailureCounter = jobFailureCounter;
        this.jobProcessingTimer = jobProcessingTimer;
    }

    @RabbitListener(queues = QueueNames.FILE_PROCESSING_QUEUE)
    public void handleFileProcessing(Message message, FileProcessingJobEvent event) throws IOException {
        jobProcessingTimer.record(() -> {
            try {


                Optional<Job> opt = jobRepository.findById(event.jobId());

                if (opt.isPresent() && opt.get().getJobStatus() == Job.JobStatus.DONE) {
                    return;
                }

                Integer count = (Integer) message.getMessageProperties().getHeaders().get("x-retry-count");
                int retryCount = count != null ? count : 0;
                if (retryCount >= maxRetries) {
                    rabbitTemplate.send(QueueNames.FILE_PROCESSING_DLQ, message);
                    return;
                }

                String bucket = event.bucket();
                String key = event.objectKey();
                String name = event.originalFilename() != null ? event.originalFilename() : "unnamed";
                String resultKey = "results/" + event.jobId() + "/" + name;
                String contentType = event.contentType() != null ? event.contentType() : "";

                Path tempFile = Files.createTempFile("upload-", ".bin");
                try {
                    try (ResponseInputStream<GetObjectResponse> response = s3Client.getObject(
                            GetObjectRequest.builder()
                                    .bucket(bucket)
                                    .key(key)
                                    .build())) {
                        Files.copy(response, tempFile, StandardCopyOption.REPLACE_EXISTING);
                    }

                    long size = Files.size(tempFile);
                    try (InputStream copyStream = Files.newInputStream(tempFile)) {
                        s3Client.putObject(
                                PutObjectRequest.builder()
                                        .bucket(bucket)
                                        .key(resultKey)
                                        .contentType(contentType)
                                        .build(),
                                RequestBody.fromInputStream(copyStream, size)
                        );
                    }

                    if (contentType.startsWith("image/")) {
                        ByteArrayOutputStream thumbOut = new ByteArrayOutputStream();
                        Thumbnails.of(tempFile.toFile())
                                .size(200, 200)
                                .keepAspectRatio(true)
                                .outputFormat("png")
                                .toOutputStream(thumbOut);
                        byte[] thumbBytes = thumbOut.toByteArray();
                        s3Client.putObject(
                                PutObjectRequest.builder()
                                        .bucket(bucket)
                                        .key("results/" + event.jobId() + "/thumb.png")
                                        .contentType("image/png")
                                        .build(),
                                RequestBody.fromBytes(thumbBytes)
                        );

                        ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
                        Thumbnails.of(tempFile.toFile())
                                .scale(1.0)
                                .outputFormat("jpg")
                                .outputQuality(0.9)
                                .toOutputStream(jpegOut);
                        byte[] jpegBytes = jpegOut.toByteArray();
                        s3Client.putObject(
                                PutObjectRequest.builder()
                                        .bucket(bucket)
                                        .key("results/" + event.jobId() + "/converted.jpg")
                                        .contentType("image/jpeg")
                                        .build(),
                                RequestBody.fromBytes(jpegBytes)
                        );
                    }

                    if ("application/pdf".equals(contentType)) {
                        try (PDDocument doc = Loader.loadPDF(tempFile.toFile())) {
                            PDFRenderer renderer = new PDFRenderer(doc);
                            if (doc.getNumberOfPages() > 0) {
                                BufferedImage image = renderer.renderImageWithDPI(0, 72);

                                BufferedImage thumb = Thumbnails.of(image).size(200, 200)
                                        .keepAspectRatio(true).asBufferedImage();

                                ByteArrayOutputStream out = new ByteArrayOutputStream();
                                ImageIO.write(thumb, "PNG", out);
                                s3Client.putObject(PutObjectRequest.builder()
                                                .bucket(bucket)
                                                .key("results/" + event.jobId() + "/thumb.png")
                                                .contentType("image/png")
                                                .build(),
                                        RequestBody.fromBytes(out.toByteArray())
                                );
                            }

                            int pageCount = doc.getNumberOfPages();
                            for (int i = 0; i < pageCount; i++) {
                                BufferedImage image = renderer.renderImageWithDPI(i, 150);
                                ByteArrayOutputStream out = new ByteArrayOutputStream();
                                ImageIO.write(image, "PNG", out);
                                byte[] bytes = out.toByteArray();
                                String pageKey = "results/" + event.jobId() + "/page-" + (i + 1) + ".png";
                                s3Client.putObject(PutObjectRequest.builder()
                                                .bucket(bucket)
                                                .key(pageKey)
                                                .contentType("image/png")
                                                .build(),
                                        RequestBody.fromBytes(bytes)
                                );
                            }
                        }
                    }
                    try (InputStream stream = Files.newInputStream(tempFile)) {
                        String text = tika.parseToString(stream);
                        if (text != null && !text.isBlank()) {
                            byte[] textBytes = text.getBytes(StandardCharsets.UTF_8);
                            s3Client.putObject(PutObjectRequest.builder()
                                            .bucket(bucket)
                                            .key("results/" + event.jobId() + "/extracted.txt")
                                            .contentType("text/plain; charset=utf-8")
                                            .build(),
                                    RequestBody.fromBytes(textBytes)
                            );
                        }
                    }
                    jobRepository.findById(event.jobId()).ifPresent(job -> {
                        job.setJobStatus(Job.JobStatus.DONE);
                        jobRepository.save(job);
                    });
                    jobSuccessCounter.increment();
                } catch (Exception e) {
                    if (retryCount < maxRetries) {
                        MessageProperties properties = new MessageProperties();
                        properties.setContentType(message.getMessageProperties().getContentType());
                        properties.setHeader("x-retry-count", retryCount + 1);
                        Message retryMessage = new Message(message.getBody(), properties);
                        rabbitTemplate.send(QueueNames.FILE_PROCESSING_QUEUE, retryMessage);
                    } else {
                        jobRepository.findById(event.jobId()).ifPresent(job -> {
                            job.setJobStatus(Job.JobStatus.FAILED);
                            jobRepository.save(job);
                        });
                        rabbitTemplate.send(QueueNames.FILE_PROCESSING_DLQ, message);
                        jobFailureCounter.increment();
                    }
                } finally {
                    Files.deleteIfExists(tempFile);
                }
            } catch (Exception e) {
                jobFailureCounter.increment();
            }
        });
    }
}
