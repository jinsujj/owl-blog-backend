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
import org.springframework.mock.web.MockMultipartFile;

import me.blog.backend.bounded.context.auth.application.service.KakaoAuthService;
import me.blog.backend.bounded.context.blog.adapter.in.batch.CacheManagerAdapter;
import me.blog.backend.bounded.context.blog.application.service.FileService;
import me.blog.backend.bounded.context.blog.application.service.SeriesService;

class OwnerOnlyWritesTest {
  private static final MockMultipartFile IMAGE = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1});

  private final KakaoAuthService authService = mock(KakaoAuthService.class);
  private final FileService fileService = mock(FileService.class);
  private final SeriesService seriesService = mock(SeriesService.class);
  private final FileUploadController files = new FileUploadController(fileService, authService);
  private final SeriesController series =
      new SeriesController(seriesService, authService, mock(CacheManagerAdapter.class));

  @BeforeEach
  void givenOwnerAndAnotherKakaoUser() {
    when(authService.validateToken("owner")).thenReturn(true);
    when(authService.isOwner("owner")).thenReturn(true);
    when(authService.validateToken("other")).thenReturn(true);
  }

  private List<Integer> statusesOfAllWrites(String token) {
    return List.of(
        files.uploadImage(token, IMAGE),
        files.deleteImage(token, "a.png"),
        series.createSeries(token, "s"),
        series.deleteSeries(token, "s"),
        series.addBlogToSeries(token, "s", "42")
    ).stream().map(ResponseEntity::getStatusCode).map(status -> status.value()).toList();
  }

  @Test
  void othersCannotChangeFilesOrSeries() {
    assertThat(statusesOfAllWrites(null)).containsOnly(401);
    assertThat(statusesOfAllWrites("expired")).containsOnly(401);
    assertThat(statusesOfAllWrites("other")).containsOnly(403);
    verifyNoInteractions(fileService, seriesService);
  }

  @Test
  void ownerCan() {
    assertThat(statusesOfAllWrites("owner")).containsExactly(200, 204, 200, 200, 200);
    verify(fileService).saveFile(IMAGE);
    verify(fileService).deleteFile("a.png");
  }
}
