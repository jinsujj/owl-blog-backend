package me.blog.backend.bounded.context.blog.adapter.in.api;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.blog.backend.bounded.context.blog.adapter.in.batch.CacheManagerAdapter;
import me.blog.backend.bounded.context.auth.application.service.KakaoAuthService;
import me.blog.backend.bounded.context.blog.port.out.message.BlogVisitorPublisherPort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import me.blog.backend.bounded.context.blog.application.service.BlogService;
import me.blog.backend.bounded.context.blog.domain.vo.BlogVO;
import me.blog.backend.bounded.context.blog.domain.vo.TagVO;
import me.blog.backend.bounded.context.blog.application.service.TagService;
import me.blog.backend.bounded.context.history.domain.VisitorFilter;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/blogs")
public class BlogController {
  private final BlogService blogService;
  private final TagService tagService;
  private final KakaoAuthService authService;
  private final HttpServletRequest request;
  private final CacheManagerAdapter cacheManager;
  private final BlogVisitorPublisherPort blogVisitorPublisherAdapter;

  // 카카오 계정이 있으면 누구나 로그인되므로, 글을 쓰고 고치는 요청은 로그인만 보지 않고 블로그 주인인지도 본다
  @PostMapping
  public ResponseEntity<BlogVO> postBlog(@Parameter(hidden = true) @CookieValue(value ="token", required = false) String token,
                                         @RequestBody BlogRequest blogRequest) {

    if(token == null || !authService.validateToken(token)){
      return ResponseEntity.status(401).build();
    }
    if(!authService.isOwner(token)) return ResponseEntity.status(403).build();

    BlogVO blog = blogService.postBlog(blogRequest.userId, blogRequest.title, blogRequest.content, blogRequest.thumbnailUrl, blogRequest.type);

    if(blogRequest.tags != null){
      tagService.postTags(blogRequest.tags, blog.id());
      cacheManager.refreshAllCaches();
    }

    return ResponseEntity.ok(blog);
  }

  @PutMapping("/{id}")
  public ResponseEntity<BlogVO> updateBlog(@Parameter(hidden = true) @CookieValue(value ="token", required = false) String token,
                                           @PathVariable Long id, @RequestBody BlogRequest blogRequest) {

    if(token == null || !authService.validateToken(token)){
      return ResponseEntity.status(401).build();
    }
    if(!authService.isOwner(token)) return ResponseEntity.status(403).build();

    BlogVO updatedBlog = blogService.updateBlog(id, blogRequest.userId, blogRequest.title, blogRequest.content, blogRequest.thumbnailUrl);

    if(blogRequest.tags != null){
      tagService.updateTags(blogRequest.tags, id);
      cacheManager.refreshAllCaches();
    }

    return ResponseEntity.ok(updatedBlog);
  }

  @PutMapping("/content/{id}")
  public ResponseEntity<BlogVO> updateContentBlog(@Parameter(hidden = true) @CookieValue(value ="token", required = false) String token,
                                                  @PathVariable Long id, @RequestBody String content) {

    if(token == null || !authService.validateToken(token)){
      return ResponseEntity.status(401).build();
    }
    if(!authService.isOwner(token)) return ResponseEntity.status(403).build();

    BlogVO updatedBlog = blogService.updateBlogContent(id, content);

    return ResponseEntity.ok(updatedBlog);
  }

  @PostMapping("/{id}/publish")
  public ResponseEntity<BlogVO> publishBlog(@Parameter(hidden = true) @CookieValue(value ="token", required = false) String token,
                                            @PathVariable Long id) {

    if(token == null || !authService.validateToken(token)){
      return ResponseEntity.status(401).build();
    }
    if(!authService.isOwner(token)) return ResponseEntity.status(403).build();

    BlogVO blog = blogService.publishBlog(id);
    return ResponseEntity.ok(blog);
  }

  @PostMapping("/{id}/unpublish")
  public ResponseEntity<BlogVO> unpublishBlog(@Parameter(hidden = true) @CookieValue(value ="token", required = false) String token,
                                              @PathVariable Long id) {

    if(token == null || !authService.validateToken(token)){
      return ResponseEntity.status(401).build();
    }
    if(!authService.isOwner(token)) return ResponseEntity.status(403).build();

    BlogVO blog = blogService.unPublishBlog(id);
    return ResponseEntity.ok(blog);
  }

  @GetMapping("/summary")
  public ResponseEntity<List<BlogSummary>> getAllBlogs(@CookieValue(value ="token", required = false) String token) {
    if (token != null){
      String userId = String.valueOf(authService.getUserByToken(token).id());
      return ResponseEntity.ok(blogService.getAllBlogsByUser(userId).stream()
            .map(blog -> new BlogSummary(
                    blog.id(),
                    blog.title(),
                    blog.summary(),
                    blog.thumbnailUrl(),
                    blog.readCount(),
                    blog.updatedAt(),
                    blog.publishedAt(),
                    blog.tags()
            )).toList());
    }
    return ResponseEntity.ok(blogService.getAllBlogs().stream()
            .map(blog -> new BlogSummary(
                    blog.id(),
                    blog.title(),
                    blog.summary(),
                    blog.thumbnailUrl(),
                    blog.readCount(),
                    blog.updatedAt(),
                    blog.publishedAt(),
                    blog.tags()
            )).toList());
  }

  @GetMapping("/series")
  public ResponseEntity<Map<String, List<BlogVO>>> getBlogsBySeries() {
    return ResponseEntity.ok(blogService.getBlogGroupBySeries());
  }



  @GetMapping("/{id}")
  public ResponseEntity<BlogVO> getBlogById(@PathVariable Long id) {
    var blog = blogService.getBlogById(id);
    return ResponseEntity.of(blog);
  }

  // 글 화면이 브라우저에서 실행되면 프론트엔드가 부른다. 글 조회(GET)에서 기록하면 HTML만 받아 가는 봇이 방문으로 세지고,
  // 구글이 미리 불러온 글을 연 독자는 구글 IP로 잡혀 빠졌다(2026-12-26 로그 확인)
  @PostMapping("/{id}/visits")
  public ResponseEntity<Void> recordVisit(@PathVariable Long id,
                                          @RequestHeader(value = "User-Agent", required = false) String userAgent,
                                          @RequestBody(required = false) VisitRequest visit) {
    if (blogService.getBlogById(id).isEmpty()) return ResponseEntity.notFound().build();
    if (!VisitorFilter.isBot(userAgent)) {
      saveVisitorIpHistory(String.valueOf(id), userAgent, visit == null ? null : visit.referrer());
    }
    return ResponseEntity.noContent().build();
  }

  private void saveVisitorIpHistory(String blogId, String userAgent, String referrer) {
    String ipAddress = request.getHeader("X-Forwarded-For");
    String remoteAddr = request.getRemoteAddr();
    String clientIp = (ipAddress != null && !ipAddress.isEmpty())
            ? ipAddress.split(",")[0].trim()
            : remoteAddr;

    log.debug("[Visitor IP] X-Forwarded-For: {} | RemoteAddr: {} | FinalClientIp: {}", ipAddress, remoteAddr, clientIp);

    try {
        blogVisitorPublisherAdapter.publish(clientIp, blogId, userAgent, referrer);
    } catch (Exception e) {
        log.warn("[Visitor IP] 기록 실패: {}", e.toString());
    }
  }


  @GetMapping("/type/{type}")
  public ResponseEntity<BlogVO> getBlogsByType(@PathVariable String type) {
    return ResponseEntity.ok(blogService.getBlogByType(type));
  }

  @GetMapping("/tags")
  public ResponseEntity<TagVO[]> getTagsAll(){
    return ResponseEntity.ok(tagService.getTagsAll());
  }

  @GetMapping("/{id}/tags")
  public ResponseEntity<TagVO[]> getTagsById(@PathVariable Long id){
    return ResponseEntity.ok(tagService.getTagByBlogId(id));
  }

  @PostMapping("/caches/refresh")
  public ResponseEntity<Void> refreshCache(){
    cacheManager.refreshAllCaches();
    return ResponseEntity.noContent().build();
  }

  public record VisitRequest(String referrer) {}

  public record BlogRequest(String userId, String title, String content, String thumbnailUrl, List<TagVO> tags, String type) {}

  public record BlogSummary(Long id, String title, String summary, String thumbnailUrl, int readCount, LocalDateTime updatedAt, LocalDateTime publishedAt, TagVO[] tags) {}
}
