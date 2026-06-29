package me.blog.backend.bounded.context.blog.domain;

import me.blog.backend.bounded.context.blog.domain.model.BlogEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 썸네일 저장 누락 이슈(Bug ①)의 백엔드 계약 검증.
 * 백엔드는 빈/누락된 썸네일로 기존 값을 덮어쓰지 않는다 — 진짜 원인은 프론트가 빈 값을 보내는 데 있다.
 */
class BlogEntityThumbnailTest {

  @Test
  void empty_thumbnail_does_not_overwrite_existing() {
    BlogEntity blog = new BlogEntity("author", "title", "content", "https://cdn/keep.png");

    blog.upLoadThumbnailUrl("");

    assertThat(blog.getThumbnailUrl()).isEqualTo("https://cdn/keep.png");
  }

  @Test
  void null_thumbnail_does_not_overwrite_existing() {
    BlogEntity blog = new BlogEntity("author", "title", "content", "https://cdn/keep.png");

    blog.upLoadThumbnailUrl(null);

    assertThat(blog.getThumbnailUrl()).isEqualTo("https://cdn/keep.png");
  }

  @Test
  void new_thumbnail_overwrites_existing() {
    BlogEntity blog = new BlogEntity("author", "title", "content", "https://cdn/old.png");

    blog.upLoadThumbnailUrl("https://cdn/new.png");

    assertThat(blog.getThumbnailUrl()).isEqualTo("https://cdn/new.png");
  }
}
