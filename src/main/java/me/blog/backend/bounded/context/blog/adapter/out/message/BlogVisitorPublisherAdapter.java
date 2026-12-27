package me.blog.backend.bounded.context.blog.adapter.out.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.blog.backend.bounded.context.blog.port.out.message.BlogVisitorPublisherPort;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class BlogVisitorPublisherAdapter implements BlogVisitorPublisherPort {
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // 글 조회 응답을 붙잡지 않도록 별도 스레드에서 보낸다. 브로커가 꺼져 있으면 send()가 max.block.ms만큼 멈춘다
    @Async
    @Override
    public void publish(String ipAddress, String blogId, String userAgent, String referrer) {
        Map<String, String> payload = new HashMap<>();
        String timestamp = ZonedDateTime.now(ZoneId.of("Asia/Seoul")).format(TIMESTAMP_FORMATTER);

        payload.put("ipAddress", ipAddress);
        payload.put("blogId", blogId);
        payload.put("timestamp", timestamp);
        payload.put("userAgent", userAgent);
        payload.put("referrer", referrer);

        try {
            String message = objectMapper.writeValueAsString(payload);
            kafkaTemplate.send("ip-history", message).whenComplete((result, ex) -> {
                if (ex != null) log.warn("Failed to deliver ip-history event: {}", ex.toString());
            });
            log.debug("Published ip-history created event: {}", message);

        } catch (Exception e) {
            // 방문 기록은 놓쳐도 되는 정보라, 방문마다 스택 트레이스를 남기지 않고 한 줄만 남긴다
            log.warn("Failed to publish ip-history event: {}", e.toString());
        }
    }
}
