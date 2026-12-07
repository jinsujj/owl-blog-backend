package me.blog.backend.bounded.context.blog.port.in.message;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;

public interface BlogSummaryConsumerPort {
    void consume(ConsumerRecord<String, String> record) throws JsonProcessingException;
}
