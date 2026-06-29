package me.blog.backend.bounded.context.blog.cache;

import me.blog.backend.bounded.context.blog.adapter.out.cache.BlogCacheAdapter;
import me.blog.backend.bounded.context.blog.adapter.out.database.BlogRepositoryAdapter;
import me.blog.backend.bounded.context.blog.domain.vo.BlogVO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;

import static org.mockito.Mockito.verify;

/**
 * 개별 무효화(Bug ②-B) 검증: evict 는 해당 글 키와 목록 키(blog:all)를 모두 지워
 * 전체 재빌드 실패 시에도 stale 값이 남지 않게 한다.
 */
@ExtendWith(MockitoExtension.class)
class BlogCacheAdapterEvictTest {

  @Mock
  private RedisTemplate<String, BlogVO> redisTemplate;
  @Mock
  private BlogRepositoryAdapter blogRepository;

  @Test
  void evict_deletes_both_the_id_key_and_the_list_key() {
    BlogCacheAdapter adapter = new BlogCacheAdapter(redisTemplate, blogRepository);

    adapter.evict(42L);

    verify(redisTemplate).delete("blog:42");
    verify(redisTemplate).delete("blog:all");
  }
}
