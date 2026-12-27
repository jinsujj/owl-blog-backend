package me.blog.backend.bounded.context.blog.adapter.out.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import me.blog.backend.common.exception.FileStorageException;

class LocalFileStorageAdapterTest {
  @TempDir
  private Path root;
  private Path outside;
  private LocalFileStorageAdapter storage;

  @BeforeEach
  void givenAFileNextToTheUploadFolder() throws IOException {
    outside = Files.writeString(root.resolve("app.jar"), "app");
    Files.createDirectory(root.resolve("images"));
    var properties = new FileStorageProperties();
    properties.setUploadDir(root.resolve("images").toString());
    properties.setBaseUrl("https://example.com/images");
    storage = new LocalFileStorageAdapter(properties);
  }

  @Test
  void savesAndDeletesInsideTheUploadFolder() {
    var saved = storage.saveFile(new MockMultipartFile("file", "한글 이름.png", "image/png", new byte[] {1}));

    assertThat(saved.getFileUrl()).isEqualTo("https://example.com/images/한글_이름.png");
    storage.deleteFile("한글_이름.png");
    assertThat(root.resolve("images")).isEmptyDirectory();
  }

  @Test
  void cannotReachFilesOutsideTheUploadFolder() {
    for (String name : new String[] {"../app.jar", outside.toString(), "x/../../app.jar", "..", ""}) {
      assertThatThrownBy(() -> storage.deleteFile(name)).as(name).isInstanceOf(FileStorageException.class);
    }
    assertThatThrownBy(() -> storage.saveFile(new MockMultipartFile("file", "../new.png", "image/png", new byte[] {1})))
        .isInstanceOf(FileStorageException.class);
    assertThat(outside).hasContent("app");
    assertThat(root.resolve("new.png")).doesNotExist();
  }
}
