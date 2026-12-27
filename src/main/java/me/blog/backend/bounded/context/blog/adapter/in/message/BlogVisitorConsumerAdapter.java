package me.blog.backend.bounded.context.blog.adapter.in.message;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.blog.backend.bounded.context.blog.adapter.out.database.BlogRepository;
import me.blog.backend.bounded.context.blog.domain.model.BlogEntity;
import me.blog.backend.bounded.context.blog.port.in.message.BlogVisitorConsumerPort;
import me.blog.backend.bounded.context.history.application.service.GeolocationService;
import me.blog.backend.bounded.context.history.domain.VisitorFilter;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@Component
@RequiredArgsConstructor
public class BlogVisitorConsumerAdapter implements BlogVisitorConsumerPort {
    private final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GeolocationService geolocationService;
    private final BlogRepository blogRepository;

    @Override
    @KafkaListener(topics = "ip-history", groupId = "ip-history-group")
    public void consume(ConsumerRecord<String, String> record) throws JsonProcessingException {
        // 형식이 깨진 메시지는 JsonProcessingException·IllegalArgumentException 등으로 바로 DLT에 가고,
        // IP 위치 조회나 DB가 잠깐 실패한 메시지는 에러 핸들러가 다시 시도한다(KafkaErrorHandlerConfig)
        JsonNode jsonNode = objectMapper.readTree(record.value());
        String ipAddress = requiredText(jsonNode, "ipAddress");
        String timestamp = requiredText(jsonNode, "timestamp");
        Long blogId = Long.parseLong(requiredText(jsonNode, "blogId"));
        LocalDateTime createdTime = LocalDateTime.parse(timestamp, TIMESTAMP_FORMATTER);

        // 집 VPN·내부 주소의 방문은 남기지 않는다(예전에는 192로 시작하는 주소만 걸렀다)
        if (VisitorFilter.isPrivateAddress(ipAddress)) return;
        log.debug("Received IP visit: ipAddress={}, timestamp={}", ipAddress, createdTime);

        // 같은 방문을 다시 받으면 INSERT 전에 거른다. 유니크 제약에 맡기면 Hibernate가 매번 ERROR 로그를 남긴다
        if (geolocationService.isRecorded(ipAddress, blogId, createdTime)) {
            log.debug("Duplicate visit skipped: ip={}, blogId={}, createdAt={}", ipAddress, blogId, createdTime);
            return;
        }

        try {
            if (!geolocationService.saveIPInformation(ipAddress, blogId, createdTime,
                    optionalText(jsonNode, "userAgent"), optionalText(jsonNode, "referrer"))) {
                log.debug("Google-owned visit not recorded: blogId={}", blogId);
                return;
            }
        } catch (DataIntegrityViolationException duplicate) {
            // 위 확인과 저장 사이에 같은 방문이 먼저 들어온 경우: 유니크 제약이 걸러 낸 정상 상황이라 조회수도 다시 올리지 않는다
            log.debug("Duplicate geo-location entry ignored: ip={}, blogId={}, createdAt={}", ipAddress, blogId, createdTime);
            return;
        }

        // 엔티티 값을 바꾸는 방식은 트랜잭션 밖이라 저장되지 않았다. UPDATE 쿼리로 바로 올린다
        blogRepository.findById(blogId)
            .filter(BlogEntity::isPublished)
            .ifPresent(blog -> blogRepository.incrementReadCount(blogId));
    }

    private String optionalText(JsonNode node, String field) {
        String value = node.path(field).asText(null);
        // 방문자가 보내는 값이라 길이를 믿지 않고 칼럼 길이(255)에 맞춘다
        return value == null || value.length() <= 255 ? value : value.substring(0, 255);
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException("ip-history message has no " + field);
        }
        return value.asText();
    }
}
