package me.blog.backend.bounded.context.blog.application.service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.blog.backend.bounded.context.blog.domain.model.BlogEntity;
import me.blog.backend.bounded.context.blog.domain.model.BlogSeriesEntity;
import me.blog.backend.bounded.context.blog.domain.vo.BlogSeriesVO;
import me.blog.backend.bounded.context.blog.port.in.service.BlogUseCase;
import me.blog.backend.bounded.context.blog.port.in.service.SummaryUseCase;
import me.blog.backend.bounded.context.blog.port.out.cache.BlogCachePort;
import me.blog.backend.bounded.context.blog.port.out.repository.BlogRepositoryPort;
import me.blog.backend.bounded.context.blog.port.out.cache.BlogSeriesCachePort;
import me.blog.backend.bounded.context.blog.port.out.repository.BlogSeriesRepositoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.blog.backend.common.exception.BlogNotFoundException;
import me.blog.backend.bounded.context.blog.domain.vo.BlogVO;

@Slf4j
@Service
@RequiredArgsConstructor
public class BlogService implements BlogUseCase {
  private final BlogRepositoryPort blogRepository;
  private final BlogSeriesRepositoryPort blogSeriesRepository;
  private final BlogCachePort blogCache;
  private final BlogSeriesCachePort blogSeriesCache;
  private final SummaryUseCase aiService;

  @Override
  @Transactional
  public BlogVO postBlog(String userId, String title, String content, String thumbnailUrl, String type){
    if(type != null && !type.isEmpty())
      return postBlogWithType(userId, title, content, thumbnailUrl, type);

    BlogEntity blog = new BlogEntity(userId, title, content, thumbnailUrl);
    BlogEntity savedBlog = blogRepository.save(blog);
    refreshCache(savedBlog.getId());
    return BlogVO.fromEntity(savedBlog);
  }

  private BlogVO postBlogWithType(String userId, String title, String content, String thumbnailUrl, String type) {
    return blogCache.findByType(type)
        .map(BlogVO::id)  // blogId from cache
        .or(() -> blogRepository.findByType(type).map(BlogEntity::getId)) // blogId from db
        .map(id -> updateBlog(id, userId, title, content, thumbnailUrl))
        .orElseThrow(() -> new BlogNotFoundException(type));
  }


  @Override
  @Transactional
  public BlogVO updateBlog(Long id, String userId, String newTitle, String newContent, String thumbNailUrl) {
    BlogEntity blogEntity = blogRepository.findById(id)
      .orElseThrow(() -> new BlogNotFoundException("Blog with ID %s not found".formatted(id)));

    blogEntity.setAuthor(userId);
    blogEntity.setTitle(newTitle);
    blogEntity.setContent(newContent);
    blogEntity.setUpdatedAt(LocalDateTime.now());
    blogEntity.upLoadThumbnailUrl(thumbNailUrl);

    BlogEntity savedEntity = blogRepository.save(blogEntity);

    refreshCache(id);
    // 게시된 글을 고치면 요약도 새로 만든다. 임시 글은 게시할 때 요약한다.
    if (savedEntity.isPublished())
      queueAiSummary(id);

    return BlogVO.fromEntity(savedEntity);
  }

  @Override
  @Transactional
  public BlogVO updateBlogContent(Long id, String newContent) {
    BlogEntity blogEntity = blogRepository.findById(id)
      .orElseThrow(() -> new BlogNotFoundException("Blog with ID %s not found".formatted(id)));

    blogEntity.setContent(newContent);
    BlogEntity savedEntity = blogRepository.save(blogEntity);

    refreshCache(id);
    queueAiSummary(id);

    return BlogVO.fromEntity(savedEntity);
  }

  @Override
  @Transactional(readOnly = true)
  public List<BlogVO> getAllBlogs() {
    List<BlogVO> cachedBlogs = blogCache.findAll();
    return cachedBlogs.isEmpty()
        // from db
        ? blogRepository.findAll().stream()
        .filter(BlogEntity::isPublished)
        .map(BlogVO::fromEntity)
        .toList()
        // from cache
        : cachedBlogs.stream()
        .filter(blog -> blog.publishedAt() != null)
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<BlogVO> getAllBlogsByUser(String userId) {
    List<BlogVO> cachedBlogs = blogCache.findByAuthor(userId);
    return cachedBlogs.isEmpty()
        // from db
        ? blogRepository.findByAuthor(userId).stream()
        .map(BlogVO::fromEntity)
        .collect(Collectors.toList())
        // from cache
        : cachedBlogs;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<BlogVO> getBlogById(Long id) {
    return blogCache.findById(id).or(
      () -> blogRepository.findById(id).map(BlogVO::fromEntity)
    );
  }

  @Override
  @Transactional(readOnly = true)
  public BlogVO getBlogByType(String type) {
    //from cache
    return blogCache.findByType(type).orElseGet(() ->
        // from db
        BlogVO.fromEntity(blogRepository.findByType(type).orElse((
          // default data
          new BlogEntity("","","""
          {
            "blocks": [
              {
                "id": "",
                "type": "paragraph",
                "data": {
                  "text": ""
                }
              }
            ],
            "version": ""
          }
          """))))
    );
  }

  @Override
  @Transactional(readOnly = true)
  public Map<String, List<BlogVO>> getBlogGroupBySeries(){
    List<BlogSeriesVO> cachedSeries = new ArrayList<>(blogSeriesCache.findAll());

    if (cachedSeries.isEmpty()) {
        List<BlogSeriesEntity> list = blogSeriesRepository.findAll();
        for (BlogSeriesEntity blog : list) {
            cachedSeries.add(BlogSeriesVO.fromEntity(blog));
        }
        cachedSeries.sort(Comparator.comparing(BlogSeriesVO::id));
    } else {
        cachedSeries.sort(Comparator.comparing(BlogSeriesVO::id));
    }
    
    return cachedSeries.stream()
        .collect(Collectors.groupingBy(BlogSeriesVO::seriesName,
            Collectors.mapping(BlogSeriesVO::blog, Collectors.toList())));
  }

  @Override
  @Transactional
  public BlogVO publishBlog(Long id){
   BlogEntity blog = blogRepository.findById(id)
       .orElseThrow(() -> new BlogNotFoundException(String.format("Blog with ID %s not found", id)));

   blog.publish();

   refreshCache(id);
   queueAiSummary(id);

   return BlogVO.fromEntity(blog);
  }

  @Override
  @Transactional
  public BlogVO unPublishBlog(Long id){
   BlogEntity blog = blogRepository.findById(id)
       .orElseThrow(() -> new BlogNotFoundException(String.format("Blog with ID %s not found", id)));

   blog.unpublish();
   refreshCache(id);

   return BlogVO.fromEntity(blog);
  }

  // protect third party service error to service error
  // 개별 키를 먼저 무효화한 뒤 전체 재빌드한다. 재빌드가 실패하더라도 해당 글의
  // stale 캐시는 남지 않으므로 읽기가 DB(최신)로 폴백된다.
  private void refreshCache(Long id) {
    blogCache.evict(id);
    try {
      blogCache.putAll();
    } catch (Exception e) {
      log.error("Failed to refresh cache: {}", e.getMessage());
    }
  }

  private void queueAiSummary(Long id) {
    try{
      aiService.publishSummary(id);
    } catch (Exception e) {
      log.error("Failed to queue AI summary: {}", e.getMessage());
    }
  }
}
