package vn.studyassistant.aigeneration.service;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiRateLimitService {
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
	private static final int DAILY_LIMIT = 15;
	private static final Duration MIN_INTERVAL = Duration.ofSeconds(30);
	private final JdbcTemplate jdbcTemplate;
	private final Clock clock;

	@Autowired
	public AiRateLimitService(JdbcTemplate jdbcTemplate) {
		this(jdbcTemplate, Clock.systemUTC());
	}

	AiRateLimitService(JdbcTemplate jdbcTemplate, Clock clock) {
		this.jdbcTemplate = jdbcTemplate;
		this.clock = clock;
	}

	@Transactional
	public void acquire(UUID userId) {
		Instant now = clock.instant();
		LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
		jdbcTemplate.update("INSERT INTO ai_rate_limits(user_id, window_date, request_count) VALUES (?, ?, 0) ON CONFLICT (user_id) DO NOTHING", userId, Date.valueOf(today));
		RateState state = jdbcTemplate.queryForObject(
				"SELECT window_date, request_count, last_request_at FROM ai_rate_limits WHERE user_id = ? FOR UPDATE",
				(rs, row) -> new RateState(rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getTimestamp(3)), userId);
		int count = state.windowDate().equals(today) ? state.count() : 0;
		Instant retryAt = null;
		if (count >= DAILY_LIMIT) {
			retryAt = today.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
		}
		if (retryAt == null && state.lastRequestAt() != null) {
			Instant intervalRetry = state.lastRequestAt().toInstant().plus(MIN_INTERVAL);
			if (now.isBefore(intervalRetry)) retryAt = intervalRetry;
		}
		if (retryAt != null) throw new GeminiException(HttpStatus.TOO_MANY_REQUESTS, "Đã đạt giới hạn sinh đề, vui lòng thử lại sau", retryAt);
		jdbcTemplate.update("UPDATE ai_rate_limits SET window_date = ?, request_count = ?, last_request_at = ? WHERE user_id = ?",
				Date.valueOf(today), count + 1, Timestamp.from(now), userId);
	}

	private record RateState(LocalDate windowDate, int count, Timestamp lastRequestAt) {}
}
