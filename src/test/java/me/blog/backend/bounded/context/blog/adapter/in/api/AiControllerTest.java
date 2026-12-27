package me.blog.backend.bounded.context.blog.adapter.in.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import me.blog.backend.bounded.context.auth.application.service.KakaoAuthService;
import me.blog.backend.bounded.context.blog.application.service.AiService;
import me.blog.backend.common.exception.SummaryPublishException;

@ExtendWith(MockitoExtension.class)
class AiControllerTest {
  @Mock
  private AiService aiService;
  @Mock
  private KakaoAuthService authService;
  @InjectMocks
  private AiController controller;

  @Test
  void rejectsRequestWithoutToken() {
    assertThat(controller.summaryBlog(null, 1303L).getStatusCode().value()).isEqualTo(401);
    verify(aiService, never()).publishSummary(anyLong());
  }

  @Test
  void rejectsInvalidToken() {
    when(authService.validateToken("bad")).thenReturn(false);

    assertThat(controller.summaryBlog("bad", 1303L).getStatusCode().value()).isEqualTo(401);
    verify(aiService, never()).publishSummary(anyLong());
  }

  @Test
  void rejectsAnotherKakaoUser() {
    when(authService.validateToken("other")).thenReturn(true);

    assertThat(controller.summaryBlog("other", 1303L).getStatusCode().value()).isEqualTo(403);
    verify(aiService, never()).publishSummary(anyLong());
  }

  @Test
  void answersServiceUnavailableWhenKafkaRejectsTheRequest() {
    when(authService.validateToken("good")).thenReturn(true);
    when(authService.isOwner("good")).thenReturn(true);
    doThrow(new SummaryPublishException("kafka down", new RuntimeException()))
        .when(aiService).publishSummary(1303L);

    assertThat(controller.summaryBlog("good", 1303L).getStatusCode().value()).isEqualTo(503);
  }

  @Test
  void acceptsRequestWhenPublished() {
    when(authService.validateToken("good")).thenReturn(true);
    when(authService.isOwner("good")).thenReturn(true);

    assertThat(controller.summaryBlog("good", 1303L).getStatusCode().value()).isEqualTo(204);
    verify(aiService).publishSummary(1303L);
  }
}
