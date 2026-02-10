package uploadapi.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MetricsConfig {

    @Bean
    public Counter uploadSuccessCounter(MeterRegistry registry) {
        return registry.counter("file.upload.total", "outcome", "success");
    }

    @Bean
    public Counter uploadFailureCounter(MeterRegistry registry) {
        return registry.counter("file.upload.total", "outcome", "failure");
    }

    @Bean
    public Timer uploadTimer(MeterRegistry registry) {
        return registry.timer("file.upload.duration");
    }
}
