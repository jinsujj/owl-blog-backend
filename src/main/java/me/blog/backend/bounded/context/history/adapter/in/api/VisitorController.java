package me.blog.backend.bounded.context.history.adapter.in.api;

import me.blog.backend.bounded.context.history.domain.vo.CoordinateWithBlogVO;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Parameter;
import me.blog.backend.bounded.context.auth.application.service.KakaoAuthService;
import me.blog.backend.bounded.context.history.application.service.GeolocationService;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("visitor")
public class VisitorController {
  private final GeolocationService geolocationService;
  private final KakaoAuthService authService;

  public VisitorController(GeolocationService geolocationService, KakaoAuthService authService) {
    this.geolocationService = geolocationService;
    this.authService = authService;
  }

  @GetMapping("/todayCnt")
  public ResponseEntity<Long> getTodayCnt(){
    return ResponseEntity.ok(geolocationService.getTodayCount());
  }

  @GetMapping("/totalCnt")
  public ResponseEntity<Long> getTotalCnt(){
    return ResponseEntity.ok(geolocationService.getTotalCount());
  }

  @GetMapping("/coordinate/history")
  public ResponseEntity<List<CoordinateWithBlogVO>> getIpHistory(
          @Parameter(hidden = true) @CookieValue(value = "token", required = false) String token,
          @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
          @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
          @RequestParam(value ="ip", required = false) String ipAddress){

    if (token == null || !authService.validateToken(token)) return ResponseEntity.status(401).build();
    // 카카오 계정이 있으면 누구나 로그인되므로, 방문자 IP는 블로그 주인에게만 보여준다
    if (!authService.isOwner(token)) return ResponseEntity.status(403).build();

    List<CoordinateWithBlogVO> result = geolocationService.getCoordinatesHistoryWithAIpAddress(from, to, ipAddress);
    return ResponseEntity.ok(result);
  }
}
