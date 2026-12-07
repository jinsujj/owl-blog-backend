package me.blog.backend.bounded.context.history.adapter.out.database;

import java.time.LocalDateTime;
import java.util.List;

import me.blog.backend.bounded.context.history.domain.model.GeoLocationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GeoLocationRepository extends JpaRepository<GeoLocationEntity, Long> {
  long countByCreatedAtBetween(LocalDateTime from, LocalDateTime to);
  List<GeoLocationEntity> findByCreatedAtBetween(LocalDateTime from, LocalDateTime to);
  List<GeoLocationEntity> findByCreatedAtBetweenOrderByQueryAsc(LocalDateTime from, LocalDateTime to);
  List<GeoLocationEntity> findByCreatedAtBetweenAndQueryOrderByQueryAsc(LocalDateTime from, LocalDateTime to, String query);

  @Query("select count(g) > 0 from GeoLocationEntity g"
      + " where g.query = :query and g.blog_id = :blogId and g.createdAt = :createdAt")
  boolean existsVisit(@Param("query") String query, @Param("blogId") Long blogId,
      @Param("createdAt") LocalDateTime createdAt);
}
