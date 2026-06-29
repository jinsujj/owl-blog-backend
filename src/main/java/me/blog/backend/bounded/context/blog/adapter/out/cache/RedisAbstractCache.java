package me.blog.backend.bounded.context.blog.adapter.out.cache;


import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@RequiredArgsConstructor
public abstract class RedisAbstractCache<T>{
    // 전체 재빌드(putAll)가 유일한 무효화 수단이므로, 재빌드가 실패해 stale 값이
    // 남는 경우를 대비한 안전장치 TTL. 쓰기 시점엔 evict + putAll 로 즉시 갱신된다.
    private static final Duration CACHE_TTL = Duration.ofDays(1);

    protected abstract RedisTemplate<String, T> redisTemplate();
    protected abstract String getKeyPrefix(); // e.g., "blog", "series"
    protected abstract String getListKey();   // e.g., "blog:all"
    protected abstract List<T> loadSource();  // child class's DB source
    protected abstract Long getId(T item);

    public List<T> findAll(){
        try {
            List<T> rawList = redisTemplate().opsForList().range(getListKey(), 0, -1);
            if (rawList == null || rawList.isEmpty())
                return List.of();

            return rawList;
        } catch (RedisConnectionFailureException e) {
            log.warn("Redis connection failed while fetching {} list", getKeyPrefix(), e);
            return List.of();
        } catch (Exception e) {
            log.error("Unexpected error while fetching {} list", getKeyPrefix(), e);
            return List.of();
        }
    }

    public Optional<T> findById(Long id) {
        try {
            T value = redisTemplate().opsForValue().get(getKeyPrefix() + ":" + id);
            return Optional.ofNullable(value);
        } catch (RedisConnectionFailureException e) {
            log.warn("Redis connection failed while fetching {}:{}", getKeyPrefix(), id, e);
            return Optional.empty();
        } catch (Exception e) {
            log.error("Unexpected error while fetching {}:{}", getKeyPrefix(), id, e);
            return Optional.empty();
        }
    }

    @Transactional(readOnly = true)
    public void putAll() {
        try {
            // init
            List<T> dataList = loadSource();
            if (dataList == null || dataList.isEmpty()) return;

            // delete
            redisTemplate().delete(getListKey());
            Set<String> keys = redisTemplate().keys(getKeyPrefix() + ":*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate().delete(keys);
            }
            // update
            dataList.forEach(item -> {
                String key = getKeyPrefix() + ":" + getId(item);
                redisTemplate().opsForValue().set(key, item, CACHE_TTL);
                redisTemplate().opsForList().rightPush(getKeyPrefix()+":all", item);
            });
            redisTemplate().expire(getListKey(), CACHE_TTL);
        } catch (RedisConnectionFailureException e) {
            log.warn("Redis connection failed while updating {} cache", getKeyPrefix(), e);
        } catch (Exception e) {
            log.error("Unexpected error while updating {} cache", getKeyPrefix(), e);
        }
    }

    /**
     * 특정 id 의 캐시를 즉시 무효화한다. 전체 재빌드(putAll)가 실패하더라도 해당 키와
     * 목록(blog:all)에 stale 값이 남지 않게 하여, 읽기가 DB(최신)로 폴백되도록 보장한다.
     */
    public void evict(Long id) {
        try {
            redisTemplate().delete(getKeyPrefix() + ":" + id);
            redisTemplate().delete(getListKey());
        } catch (RedisConnectionFailureException e) {
            log.warn("Redis connection failed while evicting {}:{}", getKeyPrefix(), id, e);
        } catch (Exception e) {
            log.error("Unexpected error while evicting {}:{}", getKeyPrefix(), id, e);
        }
    }
}
