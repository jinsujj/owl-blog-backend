package me.blog.backend.bounded.context.blog.adapter.in.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.web.bind.annotation.CookieValue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import me.blog.backend.common.logging.LoggingAspect;

// LoggingAspect의 포인트컷이 adapter.in.api 패키지라, 가짜 컨트롤러를 같은 패키지에 둔다
class LoggingAspectTest {
  private static final String TOKEN = "eyJ.test-token.signature";

  public static class FakeController {
    public String update(@CookieValue("token") String token, Long id, String body) {
      return "updated " + id;
    }

    public String fail(@CookieValue("token") String token) {
      throw new IllegalStateException("boom");
    }
  }

  private final Logger logger = (Logger) LoggerFactory.getLogger(LoggingAspect.class);
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
  private Level previousLevel;
  private FakeController controller;

  @BeforeEach
  void setUp() {
    previousLevel = logger.getLevel();
    logger.setLevel(Level.DEBUG);
    appender.start();
    logger.addAppender(appender);

    AspectJProxyFactory factory = new AspectJProxyFactory(new FakeController());
    factory.addAspect(new LoggingAspect());
    controller = factory.getProxy();
  }

  @AfterEach
  void tearDown() {
    logger.detachAppender(appender);
    logger.setLevel(previousLevel);
  }

  @Test
  void cookieValuesAreMaskedEvenAtDebug() {
    controller.update(TOKEN, 1303L, "본문");

    List<String> messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    assertThat(messages).noneMatch(m -> m.contains(TOKEN));
    assertThat(messages).anyMatch(m -> m.contains("args=[***, 1303, \"본문\"]"));
  }

  @Test
  void requestArgumentsAreNotLoggedAtInfo() {
    logger.setLevel(Level.INFO);

    controller.update(TOKEN, 1303L, "본문");

    assertThat(appender.list).allMatch(e -> e.getLevel() == Level.INFO);
    assertThat(appender.list).noneMatch(e -> e.getFormattedMessage().contains("본문"));
  }

  @Test
  void exceptionIsLoggedOnceWithStackTrace() {
    assertThatThrownBy(() -> controller.fail(TOKEN)).isInstanceOf(IllegalStateException.class);

    List<ILoggingEvent> errors = appender.list.stream().filter(e -> e.getLevel() == Level.ERROR).toList();
    assertThat(errors).hasSize(1);
    assertThat(errors.get(0).getThrowableProxy()).isNotNull();
    assertThat(errors.get(0).getThrowableProxy().getMessage()).isEqualTo("boom");
  }
}
