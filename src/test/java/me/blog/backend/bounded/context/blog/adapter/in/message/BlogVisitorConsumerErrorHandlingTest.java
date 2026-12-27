package me.blog.backend.bounded.context.blog.adapter.in.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;

import me.blog.backend.bounded.context.blog.adapter.out.database.BlogRepository;
import me.blog.backend.bounded.context.blog.domain.model.BlogEntity;
import me.blog.backend.bounded.context.history.application.service.GeolocationService;
import me.blog.backend.common.config.KafkaErrorHandlerConfig;

@SpringBootTest(
    classes = {KafkaAutoConfiguration.class, KafkaErrorHandlerConfig.class, BlogVisitorConsumerAdapter.class},
    properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "spring.kafka.consumer.auto-offset-reset=earliest"
    })
@EmbeddedKafka(partitions = 1, topics = {"ip-history", "ip-history.DLT"})
class BlogVisitorConsumerErrorHandlingTest {
  private static final String DLT = "ip-history.DLT";

  @Autowired
  private KafkaTemplate<String, String> kafkaTemplate;
  @Autowired
  private EmbeddedKafkaBroker broker;
  @Autowired
  private KafkaListenerEndpointRegistry registry;

  @MockitoBean
  private GeolocationService geolocationService;
  @MockitoBean
  private BlogRepository blogRepository;

  @BeforeEach
  void waitForListener() {
    for (MessageListenerContainer container : registry.getListenerContainers()) {
      ContainerTestUtils.waitForAssignment(container, 1);
    }
  }

  @Test
  void countsReadOnceForPublishedBlog() {
    givenPublishedBlog(101L);
    when(geolocationService.saveIPInformation(any(), eq(101L), any(), any(), any())).thenReturn(true);

    kafkaTemplate.send("ip-history", visit(101L));

    verify(blogRepository, timeout(10_000)).incrementReadCount(101L);
  }

  @Test
  void malformedMessageGoesToDltWithoutRetry() {
    String message = "not-json-" + UUID.randomUUID();
    try (Consumer<String, String> dlt = dltConsumer()) {
      long sentAt = System.currentTimeMillis();
      kafkaTemplate.send("ip-history", message);

      ConsumerRecord<String, String> record = awaitRecord(dlt, message);
      assertThat(record).isNotNull();
      // 재시도했다면 1초 간격으로 두 번 기다린 뒤에야 DLT에 왔을 것이다
      assertThat(System.currentTimeMillis() - sentAt).isLessThan(1_800);
      assertThat(record.headers().lastHeader("kafka_dlt-original-topic")).isNotNull();
    }
  }

  @Test
  void transientFailureIsRetriedTwiceThenSentToDlt() {
    givenPublishedBlog(102L);
    doThrow(new ResourceAccessException("ip-api.com timeout"))
        .when(geolocationService).saveIPInformation(any(), eq(102L), any(), any(), any());
    String message = visit(102L);

    try (Consumer<String, String> dlt = dltConsumer()) {
      kafkaTemplate.send("ip-history", message);

      assertThat(awaitRecord(dlt, message)).isNotNull();
    }
    verify(geolocationService, times(3)).saveIPInformation(any(), eq(102L), any(), any(), any());
    verify(blogRepository, never()).incrementReadCount(102L);
  }

  @Test
  void duplicateVisitIsNeitherRetriedNorCountedAgain() {
    givenPublishedBlog(103L);
    doThrow(new DataIntegrityViolationException("duplicate key"))
        .when(geolocationService).saveIPInformation(any(), eq(103L), any(), any(), any());

    kafkaTemplate.send("ip-history", visit(103L));

    verify(geolocationService, after(3_000).times(1)).saveIPInformation(any(), eq(103L), any(), any(), any());
    verify(blogRepository, never()).incrementReadCount(103L);
  }

  @Test
  void alreadyRecordedVisitIsSkippedBeforeInsert() {
    givenPublishedBlog(104L);
    when(geolocationService.isRecorded(any(), eq(104L), any())).thenReturn(true);

    kafkaTemplate.send("ip-history", visit(104L));

    verify(geolocationService, timeout(10_000)).isRecorded(any(), eq(104L), any());
    verify(geolocationService, after(1_000).never()).saveIPInformation(any(), eq(104L), any(), any(), any());
    verify(blogRepository, never()).incrementReadCount(104L);
  }

  @Test
  void homeVpnAndInternalAddressesAreNeitherLookedUpNorCounted() {
    givenPublishedBlog(105L);

    kafkaTemplate.send("ip-history", visit(105L, "10.23.218.2"));
    kafkaTemplate.send("ip-history", visit(105L, "172.18.0.5"));

    verify(geolocationService, after(2_000).never()).isRecorded(any(), eq(105L), any());
    verify(geolocationService, never()).saveIPInformation(any(), eq(105L), any(), any(), any());
    verify(blogRepository, never()).incrementReadCount(105L);
  }

  @Test
  void googleOwnedVisitIsNotCounted() {
    givenPublishedBlog(106L);
    when(geolocationService.saveIPInformation(any(), eq(106L), any(), any(), any())).thenReturn(false);

    kafkaTemplate.send("ip-history", visit(106L, "74.125.212.66"));

    verify(geolocationService, timeout(10_000)).saveIPInformation(eq("74.125.212.66"), eq(106L), any(), any(), any());
    verify(blogRepository, after(1_000).never()).incrementReadCount(106L);
  }

  @Test
  void browserAndReferrerAreStoredWithinColumnLength() {
    givenPublishedBlog(107L);
    String visit = visit(107L).replace("\"nonce\"", "\"userAgent\":\"" + "x".repeat(300)
        + "\",\"referrer\":\"https://www.google.com/\",\"nonce\"");

    kafkaTemplate.send("ip-history", visit);

    verify(geolocationService, timeout(10_000))
        .saveIPInformation(any(), eq(107L), any(), eq("x".repeat(255)), eq("https://www.google.com/"));
  }

  private void givenPublishedBlog(long blogId) {
    BlogEntity blog = mock(BlogEntity.class);
    when(blog.isPublished()).thenReturn(true);
    when(blogRepository.findById(blogId)).thenReturn(Optional.of(blog));
  }

  private String visit(long blogId) {
    // 사설 주소는 건너뛰므로 문서용 IP(203.0.113.0/24)를 쓴다
    return visit(blogId, "203.0.113.7");
  }

  private String visit(long blogId, String ip) {
    return "{\"ipAddress\":\"" + ip + "\",\"blogId\":\"" + blogId
        + "\",\"timestamp\":\"2026-12-07 15:00:00\",\"nonce\":\"" + UUID.randomUUID() + "\"}";
  }

  private Consumer<String, String> dltConsumer() {
    Map<String, Object> props = KafkaTestUtils.consumerProps("dlt-check-" + UUID.randomUUID(), "false", broker);
    Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
        props, new StringDeserializer(), new StringDeserializer()).createConsumer();
    broker.consumeFromAnEmbeddedTopic(consumer, DLT);
    return consumer;
  }

  private ConsumerRecord<String, String> awaitRecord(Consumer<String, String> consumer, String value) {
    long deadline = System.currentTimeMillis() + 15_000;
    while (System.currentTimeMillis() < deadline) {
      for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
        if (value.equals(record.value())) return record;
      }
    }
    return null;
  }
}
