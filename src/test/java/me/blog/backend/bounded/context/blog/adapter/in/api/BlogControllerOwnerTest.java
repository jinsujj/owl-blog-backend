package me.blog.backend.bounded.context.blog.adapter.in.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import me.blog.backend.bounded.context.auth.application.service.KakaoAuthService;
import me.blog.backend.bounded.context.blog.application.service.BlogService;

class BlogControllerOwnerTest {
  private static final BlogController.BlogRequest POST =
      new BlogController.BlogRequest("1", "t", "{}", null, null, null);

  private final BlogService blogService = mock(BlogService.class);
  private final KakaoAuthService authService = mock(KakaoAuthService.class);
  private final BlogController controller =
      new BlogController(blogService, null, authService, null, null, null);

  @BeforeEach
  void givenOwnerAndAnotherKakaoUser() {
    when(authService.validateToken("owner")).thenReturn(true);
    when(authService.isOwner("owner")).thenReturn(true);
    when(authService.validateToken("other")).thenReturn(true);
    when(authService.isOwner("other")).thenReturn(false);
  }

  private List<Integer> statusesOfAllWrites(String token) {
    return List.of(
        controller.postBlog(token, POST),
        controller.updateBlog(token, 42L, POST),
        controller.updateContentBlog(token, 42L, "{}"),
        controller.publishBlog(token, 42L),
        controller.unpublishBlog(token, 42L)
    ).stream().map(ResponseEntity::getStatusCode).map(status -> status.value()).toList();
  }

  @Test
  void anotherKakaoUserCannotWrite() {
    assertThat(statusesOfAllWrites("other")).containsOnly(403);
    verifyNoInteractions(blogService);
  }

  @Test
  void withoutLoginNothingIsWritten() {
    assertThat(statusesOfAllWrites(null)).containsOnly(401);
    assertThat(statusesOfAllWrites("expired")).containsOnly(401);
    verifyNoInteractions(blogService);
  }

  @Test
  void ownerCanWrite() {
    assertThat(statusesOfAllWrites("owner")).containsOnly(200);
    verify(blogService).updateBlogContent(42L, "{}");
    verify(blogService).publishBlog(42L);
    verify(blogService).unPublishBlog(42L);
  }
}
