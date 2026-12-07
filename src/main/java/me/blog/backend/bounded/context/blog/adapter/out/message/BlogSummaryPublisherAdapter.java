package me.blog.backend.bounded.context.blog.adapter.out.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.blog.backend.bounded.context.blog.domain.event.SummaryRequest;
import me.blog.backend.bounded.context.blog.port.out.message.BlogSummaryPublisherPort;
import me.blog.backend.common.exception.SummaryPublishException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class BlogSummaryPublisherAdapter implements BlogSummaryPublisherPort {
    // delivery.timeout.ms(3초)보다 조금 길게 기다린다
    private static final long SEND_TIMEOUT_SECONDS = 5;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    // 요약 요청은 사람이 누르는 일이라, 브로커가 받았는지 확인하고 실패하면 호출한 쪽에 알린다
    @Override
    public void publish(SummaryRequest event) {
        try{
            String json = objectMapper.writeValueAsString(event);
            kafkaTemplate.send("summary-request", json).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            log.info("Published summary-request event: {}", event);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SummaryPublishException("Interrupted while publishing summary-request: " + event, e);
        } catch(Exception e){
            throw new SummaryPublishException("Failed to publish summary-request: " + event, e);
        }
    }
}
