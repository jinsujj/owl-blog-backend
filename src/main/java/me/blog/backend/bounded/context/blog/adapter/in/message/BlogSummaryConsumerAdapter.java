package me.blog.backend.bounded.context.blog.adapter.in.message;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import me.blog.backend.bounded.context.blog.domain.event.SummaryResult;
import me.blog.backend.bounded.context.blog.port.in.message.BlogSummaryConsumerPort;
import me.blog.backend.bounded.context.blog.port.in.service.SummaryUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class BlogSummaryConsumerAdapter implements BlogSummaryConsumerPort {
    private final SummaryUseCase summaryUseCase;
    private final ObjectMapper objectMapper;

    @Override
    @KafkaListener(topics = "summary-response", groupId = "summary-listener-group")
    public void consume(ConsumerRecord<String, String> record) throws JsonProcessingException {
        // 실패하면 예외를 던져 KafkaErrorHandlerConfig의 에러 핸들러가 재시도하거나 summary-response.DLT로 보내게 한다
        SummaryResult result = objectMapper.readValue(record.value(), SummaryResult.class);
        summaryUseCase.consumeSummary(result);
    }
}
