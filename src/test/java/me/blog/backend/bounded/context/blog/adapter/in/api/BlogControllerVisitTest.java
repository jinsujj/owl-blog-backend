package me.blog.backend.bounded.context.blog.adapter.in.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import me.blog.backend.bounded.context.blog.application.service.BlogService;
import me.blog.backend.bounded.context.blog.domain.vo.BlogVO;
import me.blog.backend.bounded.context.blog.port.out.message.BlogVisitorPublisherPort;

class BlogControllerVisitTest {
  private static final String CHROME = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Chrome/159.0.0.0 Safari/537.36";
  private static final String GOOGLE = "https://www.google.com/";

  private final BlogService blogService = mock(BlogService.class);
  private final BlogVisitorPublisherPort publisher = mock(BlogVisitorPublisherPort.class);
  private final MockHttpServletRequest request = new MockHttpServletRequest();
  private final BlogController controller =
      new BlogController(blogService, null, null, request, null, publisher);

  @BeforeEach
  void givenPost42() {
    request.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.1");
    when(blogService.getBlogById(42L)).thenReturn(Optional.of(
        new BlogVO(42L, "1", "t", "{}", null, null, 0, null, null, null, null, null)));
    when(blogService.getBlogById(44L)).thenReturn(Optional.empty());
  }

  @Test
  void readingThePostApiAloneIsNotAVisit() {
    assertThat(controller.getBlogById(42L).getStatusCode().value()).isEqualTo(200);
    verify(publisher, never()).publish(any(), any(), any(), any());
  }

  @Test
  void visitReportedByBrowserIsRecordedWithItsOwnAddress() {
    var response = controller.recordVisit(42L, CHROME, new BlogController.VisitRequest(GOOGLE));

    assertThat(response.getStatusCode().value()).isEqualTo(204);
    verify(publisher).publish("203.0.113.7", "42", CHROME, GOOGLE);
  }

  @Test
  void visitWithoutBodyIsRecorded() {
    controller.recordVisit(42L, CHROME, null);
    verify(publisher).publish("203.0.113.7", "42", CHROME, null);
  }

  @Test
  void botThatRunsThePageIsNotRecorded() {
    controller.recordVisit(42L, "Mozilla/5.0 Safari/605.1.15 (Applebot/0.1)", null);
    verify(publisher, never()).publish(any(), any(), any(), any());
  }

  @Test
  void missingPostIsNotRecorded() {
    assertThat(controller.recordVisit(44L, CHROME, null).getStatusCode().value()).isEqualTo(404);
    verify(publisher, never()).publish(any(), any(), any(), any());
  }
}
