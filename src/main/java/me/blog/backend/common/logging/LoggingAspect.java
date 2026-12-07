package me.blog.backend.common.logging;

import java.lang.annotation.Annotation;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.RequestHeader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Aspect
@Component
public class LoggingAspect {
  private static final int MAX_LOG_LENGTH = 500;
  private static final String MASKED = "***";
  private final ObjectMapper objectMapper;

  public LoggingAspect() {
    objectMapper = new ObjectMapper();
    objectMapper.registerModule(new JavaTimeModule());
  }

  // api layer logging
  @Pointcut("execution(* me.blog.backend.bounded.context.blog.adapter.in.api..*(..))")
  public void controllerMethods(){}


  @Around("controllerMethods()")
  public Object logAround(ProceedingJoinPoint joinPoint) throws Throwable {
    long start = System.currentTimeMillis();
    String declaringClass = joinPoint.getSignature().getDeclaringTypeName();
    String methodName = joinPoint.getSignature().getName();

    // 인자에는 인증 토큰과 글 본문이 들어오므로 DEBUG에서만, 쿠키·헤더 값은 가려서 남긴다
    if (log.isDebugEnabled()) {
      log.debug("Start Method: {}.{} args={}", declaringClass, methodName, describeArgs(joinPoint));
    }

    Object result;
    try{
      result = joinPoint.proceed();
    }
    catch (Throwable ex){
      // 예외는 여기서 한 번만, 스택 트레이스와 함께 남긴다
      log.error("Exception in {}.{} [execution time={} ms]",
          declaringClass, methodName, System.currentTimeMillis() - start, ex);
      throw ex;
    }

    long elapsedTime = System.currentTimeMillis() - start;
    log.info("End Method: {}.{} [execution time={} ms]", declaringClass, methodName, elapsedTime);
    if (log.isDebugEnabled()) {
      log.debug("Result of {}.{}: {}", declaringClass, methodName, truncate(toJson(result)));
    }

    return result;
  }

  private String describeArgs(ProceedingJoinPoint joinPoint) {
    Object[] args = joinPoint.getArgs();
    Annotation[][] annotations = ((MethodSignature) joinPoint.getSignature()).getMethod().getParameterAnnotations();
    StringBuilder params = new StringBuilder("[");
    for (int i = 0; i < args.length; i++) {
      if (i > 0) params.append(", ");
      if (isSecret(annotations[i])) {
        params.append(MASKED);
      } else {
        params.append(args[i] != null ? truncate(toJson(args[i])) : "null");
      }
    }
    return params.append("]").toString();
  }

  private boolean isSecret(Annotation[] annotations) {
    for (Annotation annotation : annotations) {
      if (annotation instanceof CookieValue || annotation instanceof RequestHeader) return true;
    }
    return false;
  }

  private String truncate(String value) {
    if (value == null || value.length() <= MAX_LOG_LENGTH) return value;
    return value.substring(0, MAX_LOG_LENGTH) + "...(" + value.length() + " chars)";
  }

  public String toJson(Object obj){
    try{
      return objectMapper.writeValueAsString(obj);
    }
    catch (Exception ex){
      return "Error converting object to JSON" + ex.getMessage();
    }
  }
}
