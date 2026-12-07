package me.blog.backend.bounded.context.blog.service;

import me.blog.backend.bounded.context.blog.application.service.AiService;
import me.blog.backend.bounded.context.blog.domain.event.SummaryRequest;
import me.blog.backend.bounded.context.blog.domain.model.BlogEntity;
import me.blog.backend.bounded.context.blog.port.out.cache.BlogCachePort;
import me.blog.backend.bounded.context.blog.port.out.message.BlogSummaryPublisherPort;
import me.blog.backend.bounded.context.blog.port.out.repository.BlogRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiServiceTest {
  @InjectMocks
  private AiService aiService;
  @Mock
  private BlogRepositoryPort blogRepository;
  @Mock
  private BlogSummaryPublisherPort eventPublisher;
  @Mock
  private BlogCachePort blogCache;

  @Test
  void publishSummary_sends_title_and_content_with_the_request() {
    BlogEntity blog = new BlogEntity("author", "title", "{\"blocks\":[]}", "https://cdn/thumb.png");
    blog.setId(7L);
    when(blogRepository.findById(7L)).thenReturn(Optional.of(blog));

    aiService.publishSummary(7L);

    // 요약기가 블로그 API를 다시 읽지 않도록 본문까지 이벤트에 실려야 한다
    verify(eventPublisher).publish(new SummaryRequest(7L, "title", "{\"blocks\":[]}"));
  }
}
