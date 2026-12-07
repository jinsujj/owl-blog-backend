package me.blog.backend.bounded.context.blog.domain.event;

// 요약기가 블로그 API를 다시 읽지 않도록 제목과 본문(Editor.js JSON)을 함께 싣는다.
// API로 읽으면 방문 기록이 쌓여 조회수가 오른다.
public record SummaryRequest(Long id, String title, String content){};