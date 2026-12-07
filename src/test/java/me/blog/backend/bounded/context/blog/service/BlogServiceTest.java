package me.blog.backend.bounded.context.blog.service;


import me.blog.backend.bounded.context.blog.application.service.BlogService;
import me.blog.backend.bounded.context.blog.domain.model.BlogEntity;
import me.blog.backend.bounded.context.blog.domain.vo.BlogVO;
import me.blog.backend.bounded.context.blog.port.in.service.SummaryUseCase;
import me.blog.backend.bounded.context.blog.port.out.cache.BlogCachePort;
import me.blog.backend.bounded.context.blog.port.out.cache.BlogSeriesCachePort;
import me.blog.backend.bounded.context.blog.port.out.repository.BlogRepositoryPort;
import me.blog.backend.bounded.context.blog.port.out.repository.BlogSeriesRepositoryPort;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BlogServiceTest {
  @InjectMocks
  private BlogService blogService;
  @Mock
  private BlogRepositoryPort blogRepository;
  @Mock
  private BlogSeriesRepositoryPort blogSeriesRepository;
  @Mock
  private BlogCachePort blogCache;
  @Mock
  private BlogSeriesCachePort blogSeriesCache;
  @Mock
  private SummaryUseCase aiService;

  private BlogEntity blog;

  @BeforeEach
  void setUp() {
    blog = new BlogEntity("author", "title", "content", "https://cdn/thumb.png");
    blog.setId(42L);
  }

  @Test
  void updateBlog_evicts_the_id_before_rebuilding_cache() {
    when(blogRepository.findById(42L)).thenReturn(Optional.of(blog));
    when(blogRepository.save(blog)).thenReturn(blog);

    blogService.updateBlog(42L, "author", "newTitle", "newContent", "https://cdn/thumb.png");

    // 개별 무효화(evict)가 전체 재빌드(putAll)보다 먼저 일어나야, putAll 이 실패해도 stale 이 안 남는다.
    InOrder inOrder = inOrder(blogCache);
    inOrder.verify(blogCache).evict(42L);
    inOrder.verify(blogCache).putAll();
  }

  @Test
  void updateBlog_does_not_leave_stale_cache_when_rebuild_fails() {
    when(blogRepository.findById(42L)).thenReturn(Optional.of(blog));
    when(blogRepository.save(blog)).thenReturn(blog);
    // Redis 일시 장애로 전체 재빌드가 실패하는 상황을 모사
    doThrow(new RuntimeException("redis down")).when(blogCache).putAll();

    // putAll 실패는 서비스로 전파되지 않고, 그 전에 evict 가 호출되어 stale 값이 제거된다.
    assertThatCode(() ->
        blogService.updateBlog(42L, "author", "newTitle", "newContent", "https://cdn/thumb.png")
    ).doesNotThrowAnyException();

    verify(blogCache).evict(42L);
    verify(blogCache).putAll();
  }

  @Test
  void updateBlog_queues_summary_when_post_is_published() {
    blog.setPublishedAt(java.time.LocalDateTime.now().minusDays(1));
    when(blogRepository.findById(42L)).thenReturn(Optional.of(blog));
    when(blogRepository.save(blog)).thenReturn(blog);

    blogService.updateBlog(42L, "author", "newTitle", "newContent", "https://cdn/thumb.png");

    verify(aiService).publishSummary(42L);
  }

  @Test
  void updateBlog_does_not_queue_summary_for_draft() {
    when(blogRepository.findById(42L)).thenReturn(Optional.of(blog));
    when(blogRepository.save(blog)).thenReturn(blog);

    blogService.updateBlog(42L, "author", "newTitle", "newContent", "https://cdn/thumb.png");

    verify(aiService, never()).publishSummary(anyLong());
  }

  @Test
  void postBlog_evicts_the_newly_saved_id() {
    when(blogRepository.save(any(BlogEntity.class))).thenAnswer(invocation -> {
      BlogEntity saved = invocation.getArgument(0);
      saved.setId(99L);
      return saved;
    });

    blogService.postBlog("author", "title", "content", "https://cdn/thumb.png", null);

    verify(blogCache).evict(99L);
    verify(blogCache).putAll();
  }

  @Test
  void getBlogById_falls_back_to_db_when_cache_misses() {
    when(blogCache.findById(7L)).thenReturn(Optional.empty());
    BlogEntity dbBlog = new BlogEntity("author", "t", "c", "https://cdn/x.png");
    dbBlog.setId(7L);
    when(blogRepository.findById(7L)).thenReturn(Optional.of(dbBlog));

    Optional<BlogVO> result = blogService.getBlogById(7L);

    assertThatCode(() -> result.orElseThrow()).doesNotThrowAnyException();
    verify(blogRepository).findById(7L);
  }
}
