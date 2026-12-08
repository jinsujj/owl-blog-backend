package me.blog.backend.bounded.context.history.domain;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;

import me.blog.backend.bounded.context.history.domain.vo.GeoIpResponseVO;

/**
 * 방문 기록에 넣지 않는 방문(2026-12-08 블로그 주인 결정).
 * 그날 Today 278건 가운데 146건이 집 VPN(10.23.x.x)에서 블로그 주인이 글을 고치며 연 화면이었고,
 * 50건은 구글 주소(검색 봇과 구글의 페이지 렌더링)였다. 사람이 본 방문은 10여 건이었다.
 */
public final class VisitorFilter {
  private VisitorFilter() {}

  /**
   * 사설·내부 주소: 집 VPN, 도커·공유기 안쪽, 자기 자신. 위치를 알 수 없어 나라 없는 기록만 남던 주소다.
   * 문자열은 IP 리터럴로만 해석하고, 이름이면 DNS를 찾지 않고 false다.
   */
  public static boolean isPrivateAddress(String ip) {
    if (ip == null || ip.isBlank()) return false;
    String[] p = ip.trim().split("\\.", -1);
    if (p.length == 4) {
      int[] o = new int[4];
      for (int i = 0; i < 4; i++) {
        if (!p[i].matches("\\d{1,3}")) return false;
        o[i] = Integer.parseInt(p[i]);
        if (o[i] > 255) return false;
      }
      return o[0] == 10 || o[0] == 127 || o[0] == 0
          || (o[0] == 172 && o[1] >= 16 && o[1] <= 31)
          || (o[0] == 192 && o[1] == 168)
          || (o[0] == 169 && o[1] == 254)
          || (o[0] == 100 && o[1] >= 64 && o[1] <= 127); // 통신사 공유 주소 100.64.0.0/10
    }
    if (!ip.contains(":")) return false;
    try {
      // ':'가 있는 문자열은 IPv6 리터럴로만 해석되고, 잘못된 값은 DNS 조회 없이 예외가 난다
      InetAddress a = InetAddress.getByName(ip.trim());
      if (a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isAnyLocalAddress()) return true;
      return (a.getAddress()[0] & 0xfe) == 0xfc; // fc00::/7
    } catch (UnknownHostException e) {
      return false;
    }
  }

  /** 구글 소유 주소: 검색 봇(66.249.x.x), 페이지 렌더링(74.125.x.x), 구글 클라우드. ip-api.com의 isp가 Google이다. */
  public static boolean isGoogle(GeoIpResponseVO geo) {
    return geo != null && geo.isp() != null && geo.isp().toLowerCase(Locale.ROOT).contains("google");
  }
}
