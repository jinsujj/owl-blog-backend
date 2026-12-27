package me.blog.backend.bounded.context.blog.adapter.in.api;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import me.blog.backend.bounded.context.auth.application.service.KakaoAuthService;
import me.blog.backend.bounded.context.blog.application.service.AiService;
import me.blog.backend.common.exception.SummaryPublishException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AiController {
    private final AiService aiService;
    private final KakaoAuthService authService;

    @PostMapping("/ai/summary/{id}")
    public ResponseEntity<Void> summaryBlog(@Parameter(hidden = true) @CookieValue(value ="token", required = false) String token,
                                            @PathVariable Long id){
        // 요약 서버에 일을 시키는 요청이라 다른 쓰기 API처럼 블로그 주인만 쓴다
        if(token == null || !authService.validateToken(token)){
            return ResponseEntity.status(401).build();
        }
        if(!authService.isOwner(token)) return ResponseEntity.status(403).build();
        try {
            aiService.publishSummary(id);
        } catch (SummaryPublishException e) {
            // Kafka에 넣지 못했으면 요청이 접수됐다고 답하지 않는다
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        return ResponseEntity.noContent().build();
    }
}
