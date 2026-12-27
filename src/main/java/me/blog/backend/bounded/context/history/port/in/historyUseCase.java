package me.blog.backend.bounded.context.history.port.in;

import me.blog.backend.bounded.context.history.domain.vo.CoordinateWithBlogVO;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface historyUseCase {
    /** 방문을 남겼으면 true. 구글 소유 주소의 방문은 남기지 않고 false(VisitorFilter). */
    boolean saveIPInformation(String ipAddress, Long blogId, LocalDateTime createdAt, String userAgent, String referrer);
    boolean isRecorded(String ipAddress, Long blogId, LocalDateTime createdAt);
    long getTodayCount();
    long getTotalCount();
    List<CoordinateWithBlogVO> getCoordinatesHistoryWithAIpAddress(LocalDate from, LocalDate to, String ipAddress);
}
