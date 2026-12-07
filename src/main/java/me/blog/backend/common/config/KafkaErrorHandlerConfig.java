package me.blog.backend.common.config;

import java.time.format.DateTimeParseException;

import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import com.fasterxml.jackson.core.JsonProcessingException;

import me.blog.backend.common.exception.BlogNotFoundException;

@Configuration
public class KafkaErrorHandlerConfig {
  public static final String DLT_SUFFIX = ".DLT";

  // Spring Boot가 이 빈을 모든 @KafkaListener 컨테이너에 연결한다
  @Bean
  public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
    // 끝까지 실패한 메시지는 "원래 토픽.DLT"로 보낸다. 파티션 수가 달라도 되게 파티션은 Kafka가 고른다(-1)
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
        (record, ex) -> new TopicPartition(record.topic() + DLT_SUFFIX, -1));
    // 1초 간격으로 2번 더 시도하고, 그래도 실패하면 DLT로 보낸다
    DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2));
    // 형식이 깨졌거나 대상 글이 없는 메시지는 다시 해도 실패하므로 바로 DLT로 보낸다
    handler.addNotRetryableExceptions(
        JsonProcessingException.class,
        IllegalArgumentException.class,
        DateTimeParseException.class,
        BlogNotFoundException.class);
    return handler;
  }
}
