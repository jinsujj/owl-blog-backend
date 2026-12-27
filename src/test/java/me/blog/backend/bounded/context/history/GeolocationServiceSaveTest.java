package me.blog.backend.bounded.context.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import me.blog.backend.bounded.context.history.application.service.GeolocationService;
import me.blog.backend.bounded.context.history.domain.model.GeoLocationEntity;
import me.blog.backend.bounded.context.history.port.out.GeoLocationRepositoryPort;

class GeolocationServiceSaveTest {
  private final GeoLocationRepositoryPort repository = mock(GeoLocationRepositoryPort.class);
  private final GeolocationService service = new GeolocationService(repository);
  private MockRestServiceServer ipApi;

  @BeforeEach
  void bindIpApi() {
    ipApi = MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(service, "restTemplate")).build();
  }

  @Test
  void googleOwnedVisitIsNotSaved() {
    ipApi.expect(requestTo(startsWith("http://ip-api.com/json/74.125.212.66?"))).andRespond(withSuccess(
        "{\"status\":\"success\",\"country\":\"United States\",\"city\":\"Mountain View\",\"isp\":\"Google LLC\",\"query\":\"74.125.212.66\"}",
        MediaType.APPLICATION_JSON));

    assertThat(service.saveIPInformation("74.125.212.66", 1L, LocalDateTime.of(2026, 12, 8, 3, 0), "Mozilla/5.0", "https://www.google.com/")).isFalse();
    verify(repository, never()).save(any());
    ipApi.verify();
  }

  @Test
  void otherVisitIsSavedWithItsLocation() {
    ipApi.expect(requestTo(allOf(startsWith("http://ip-api.com/json/121.166.110.105?fields="), containsString("hosting"))))
        .andRespond(withSuccess(
        "{\"status\":\"success\",\"country\":\"South Korea\",\"city\":\"Gangnam-gu\",\"isp\":\"Korea Telecom\","
            + "\"mobile\":false,\"proxy\":false,\"hosting\":false,\"query\":\"121.166.110.105\"}",
        MediaType.APPLICATION_JSON));

    assertThat(service.saveIPInformation("121.166.110.105", 42L, LocalDateTime.of(2026, 12, 8, 15, 47, 13), "Mozilla/5.0", "https://www.google.com/")).isTrue();
    ArgumentCaptor<GeoLocationEntity> saved = ArgumentCaptor.forClass(GeoLocationEntity.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue().getCountry()).isEqualTo("South Korea");
    assertThat(saved.getValue().getHosting()).isEqualTo("false");
    assertThat(saved.getValue().getUserAgent()).isEqualTo("Mozilla/5.0");
    assertThat(saved.getValue().getReferrer()).isEqualTo("https://www.google.com/");
    ipApi.verify();
  }

  @Test
  void hostingAddressVisitIsNotSaved() {
    // 12/8 안도라: 호스팅 회사 서버 한 대가 브라우저 이름을 바꿔 가며 2분 동안 글 48개를 열었다
    ipApi.expect(requestTo(startsWith("http://ip-api.com/json/93.123.109.103?"))).andRespond(withSuccess(
        "{\"status\":\"success\",\"country\":\"Andorra\",\"city\":\"Andorra la Vella\",\"isp\":\"TECHOFF SRV LIMITED\","
            + "\"mobile\":false,\"proxy\":false,\"hosting\":true,\"query\":\"93.123.109.103\"}",
        MediaType.APPLICATION_JSON));

    assertThat(service.saveIPInformation("93.123.109.103", 702L, LocalDateTime.of(2026, 12, 8, 14, 0), "Mozilla/5.0", "https://www.google.com/")).isFalse();
    verify(repository, never()).save(any());
    ipApi.verify();
  }
}
