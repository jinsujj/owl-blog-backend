package me.blog.backend.bounded.context.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import me.blog.backend.bounded.context.auth.application.service.KakaoAuthService;
import me.blog.backend.bounded.context.auth.domain.model.UserEntity;
import me.blog.backend.bounded.context.auth.domain.security.JwtTokenProvider;
import me.blog.backend.bounded.context.auth.port.out.UserRepositoryPort;
import me.blog.backend.bounded.context.history.adapter.in.api.VisitorController;
import me.blog.backend.bounded.context.history.application.service.GeolocationService;

/** 방문자 IP 목록은 블로그 주인만 본다. 토큰 검사까지 실제 코드로 확인한다. */
class VisitorControllerTest {
  private static final LocalDate DAY = LocalDate.of(2026, 12, 26);

  private final JwtTokenProvider jwt = new JwtTokenProvider("test-secret-test-secret-test-secret", 60_000);
  private final UserRepositoryPort users = mock(UserRepositoryPort.class);
  private final GeolocationService service = mock(GeolocationService.class);
  private final VisitorController controller = new VisitorController(service, new KakaoAuthService(jwt, users));

  @Test
  void withoutLoginIsUnauthorized() {
    assertThat(status(null)).isEqualTo(401);
    assertThat(status("forged.token.value")).isEqualTo(401);
    verify(service, never()).getCoordinatesHistoryWithAIpAddress(any(), any(), any());
  }

  @Test
  void anotherKakaoUserIsForbidden() {
    assertThat(status(loginAs(2L))).isEqualTo(403);
    verify(service, never()).getCoordinatesHistoryWithAIpAddress(any(), any(), any());
  }

  @Test
  void ownerSeesTheList() {
    when(service.getCoordinatesHistoryWithAIpAddress(DAY, DAY, null)).thenReturn(List.of());
    assertThat(status(loginAs(1L))).isEqualTo(200);
  }

  private int status(String token) {
    return controller.getIpHistory(token, DAY, DAY, null).getStatusCode().value();
  }

  private String loginAs(Long userId) {
    long kakaoId = 9000L + userId;
    UserEntity user = new UserEntity(kakaoId, "user" + userId, null, null, null);
    ReflectionTestUtils.setField(user, "id", userId);
    when(users.findByOauthId(kakaoId)).thenReturn(Optional.of(user));
    return jwt.createToken(String.valueOf(kakaoId), null);
  }
}
