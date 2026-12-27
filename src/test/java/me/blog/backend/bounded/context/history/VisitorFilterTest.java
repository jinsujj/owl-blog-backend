package me.blog.backend.bounded.context.history;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import me.blog.backend.bounded.context.history.domain.VisitorFilter;
import me.blog.backend.bounded.context.history.domain.vo.GeoIpResponseVO;

class VisitorFilterTest {

  @ParameterizedTest
  @ValueSource(strings = {"10.23.218.2", "10.0.0.1", "172.17.0.1", "172.31.255.255", "192.168.0.24", "127.0.0.1",
      "169.254.1.1", "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1", " 10.23.218.2 "})
  void privateAndInternalAddressesAreNotRecorded(String ip) {
    assertThat(VisitorFilter.isPrivateAddress(ip)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"93.123.109.103", "121.166.110.105", "74.125.1.1", "8.8.8.8", "172.15.0.1", "172.32.0.1",
      "192.0.2.1", "192.169.0.1", "100.128.0.1", "2001:4860:4860::8888", "999.1.1.1", "10.23.218", "abc", "", "bad::zz"})
  void publicAddressesAndNonAddressesAreLeftToTheUsualPath(String ip) {
    assertThat(VisitorFilter.isPrivateAddress(ip)).isFalse();
  }

  @Test
  void nullAddressIsNotPrivate() {
    assertThat(VisitorFilter.isPrivateAddress(null)).isFalse();
  }

  @Test
  void googleIspIsGoogleOwned() {
    assertThat(VisitorFilter.isGoogle(geo("Google LLC"))).isTrue();
    assertThat(VisitorFilter.isGoogle(geo("google llc"))).isTrue();
    assertThat(VisitorFilter.isGoogle(geo("Korea Telecom"))).isFalse();
    assertThat(VisitorFilter.isGoogle(geo("TECHOFF SRV LIMITED"))).isFalse();
    assertThat(VisitorFilter.isGoogle(geo(null))).isFalse();
    assertThat(VisitorFilter.isGoogle(null)).isFalse();
  }

  @Test
  void hostingAddressIsTheOneIpApiMarksAsHosting() {
    assertThat(VisitorFilter.isHosting(hosting("true"))).isTrue();
    assertThat(VisitorFilter.isHosting(hosting("false"))).isFalse();
    assertThat(VisitorFilter.isHosting(hosting(null))).isFalse();
    assertThat(VisitorFilter.isHosting(null)).isFalse();
  }

  @Test
  void selfDeclaredBotsAndNamelessClientsAreBots() {
    assertThat(VisitorFilter.isBot("Mozilla/5.0 (Macintosh) AppleWebKit/605.1.15 Version/17.4 Safari/605.1.15 (Applebot/0.1)")).isTrue();
    assertThat(VisitorFilter.isBot("Mozilla/5.0 (compatible; Baiduspider/2.0)")).isTrue();
    assertThat(VisitorFilter.isBot("Mozilla/5.0 (X11; Linux x86_64) HeadlessChrome/159.0.0.0 Safari/537.36")).isTrue();
    assertThat(VisitorFilter.isBot(null)).isTrue();
    assertThat(VisitorFilter.isBot("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Chrome/159.0.0.0 Safari/537.36")).isFalse();
  }

  static GeoIpResponseVO geo(String isp) {
    return new GeoIpResponseVO("1.2.3.4", "success", null, null, "Country", "CC", null, null, "City", null, null, null,
        isp, null, null, null, "0", "0");
  }

  static GeoIpResponseVO hosting(String hosting) {
    return new GeoIpResponseVO("1.2.3.4", "success", null, null, "Country", "CC", null, null, "City", null, null, null,
        "Some ISP", null, null, hosting, "0", "0");
  }
}
