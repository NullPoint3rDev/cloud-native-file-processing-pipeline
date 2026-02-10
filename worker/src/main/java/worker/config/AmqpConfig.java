package worker.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import constant.QueueNames;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AmqpConfig {

    @Bean
    public MessageConverter jsonMessageConverter() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return new Jackson2JsonMessageConverter(mapper);
    }

    @Bean
    public Queue fileProcessingQueue() {
        return new Queue(QueueNames.FILE_PROCESSING_QUEUE, true);
    }

    @Bean
    public DirectExchange fileProcessingDlx() {
        return new DirectExchange("file.processing.dlx", true, false);
    }

    @Bean
    public Queue fileProcessingDlq() {
        return QueueBuilder.durable(QueueNames.FILE_PROCESSING_DLQ).build();
    }

    @Bean
    public Binding dlqBinding() {
        return BindingBuilder.bind(fileProcessingDlq()).to(fileProcessingDlx()).with(QueueNames.FILE_PROCESSING_DLQ);
    }
}
