package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class AiRateLimitServiceTest {
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
	private static final Instant NOW = Instant.parse("2026-12-15T02:00:00Z");

	@Test
	void blocksRequestsWithinThirtySecondMinimumInterval() throws Exception {
		UUID userId = UUID.randomUUID();
		JdbcTemplate jdbc = mock(JdbcTemplate.class);
		stubState(jdbc, LocalDate.ofInstant(NOW, BUSINESS_ZONE), 1, NOW.minusSeconds(10));
		AiRateLimitService service = new AiRateLimitService(jdbc, Clock.fixed(NOW, ZoneId.of("UTC")));

		assertThatThrownBy(() -> service.checkAndReserve(userId)).isInstanceOfSatisfying(GeminiException.class, error -> {
			assertThat(error.getStatus().value()).isEqualTo(429);
			assertThat(error.getRetryAt()).isEqualTo(NOW.plusSeconds(20));
		});
		verify(jdbc, never()).update(org.mockito.ArgumentMatchers.startsWith("UPDATE ai_rate_limits"), any(Object[].class));
	}

	@Test
	void reservesDailySlotAndStartsCooldownAtRequestAcceptance() throws Exception {
		UUID userId = UUID.randomUUID();
		JdbcTemplate jdbc = mock(JdbcTemplate.class);
		LocalDate today = LocalDate.ofInstant(NOW, BUSINESS_ZONE);
		stubState(jdbc, today, 0, null);
		AiRateLimitService service = new AiRateLimitService(jdbc, Clock.fixed(NOW, ZoneId.of("UTC")));

		assertThat(service.checkAndReserve(userId)).isEqualTo(today);
		verify(jdbc).update(contains("last_request_at"), any(Object[].class));
	}

	@Test
	void releasesFailedReservationOnlyFromItsOriginalDailyWindow() {
		UUID userId = UUID.randomUUID();
		JdbcTemplate jdbc = mock(JdbcTemplate.class);
		LocalDate reservationDate = LocalDate.of(2026, 12, 15);
		AiRateLimitService service = new AiRateLimitService(jdbc, Clock.fixed(NOW, ZoneId.of("UTC")));

		service.releaseOnFailure(userId, reservationDate);

		verify(jdbc).update(contains("window_date = ?"), eq(userId), eq(Date.valueOf(reservationDate)));
	}

	@Test
	void blocksRequestsAfterDailyLimitUntilNextBusinessDay() throws Exception {
		UUID userId = UUID.randomUUID();
		JdbcTemplate jdbc = mock(JdbcTemplate.class);
		stubState(jdbc, LocalDate.ofInstant(NOW, BUSINESS_ZONE), 15, NOW.minusSeconds(60));
		AiRateLimitService service = new AiRateLimitService(jdbc, Clock.fixed(NOW, ZoneId.of("UTC")));

		assertThatThrownBy(() -> service.checkAndReserve(userId)).isInstanceOfSatisfying(GeminiException.class, error -> {
			assertThat(error.getStatus().value()).isEqualTo(429);
			assertThat(error.getRetryAt()).isEqualTo(LocalDate.ofInstant(NOW, BUSINESS_ZONE).plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());
		});
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private void stubState(JdbcTemplate jdbc, LocalDate date, int count, Instant lastRequest) throws Exception {
		when(jdbc.queryForObject(anyString(), any(RowMapper.class), any(UUID.class))).thenAnswer(invocation -> {
			RowMapper mapper = invocation.getArgument(1);
			ResultSet resultSet = mock(ResultSet.class);
			when(resultSet.getDate(1)).thenReturn(Date.valueOf(date));
			when(resultSet.getInt(2)).thenReturn(count);
			when(resultSet.getTimestamp(3)).thenReturn(lastRequest == null ? null : Timestamp.from(lastRequest));
			return mapper.mapRow(resultSet, 0);
		});
	}
}
