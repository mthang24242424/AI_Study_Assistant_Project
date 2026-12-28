package vn.studyassistant.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class AnalyticsServiceTest {

	@Test
	void overviewKeepsLegacyMetricsAndSeparatesNormalAndReviewAttempts() throws Exception {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		UUID userId = UUID.randomUUID();
		when(jdbcTemplate.queryForObject(contains("FROM subjects"), eq(Long.class), eq(userId))).thenReturn(3L);
		when(jdbcTemplate.queryForObject(contains("FROM quizzes"), eq(Long.class), eq(userId))).thenReturn(5L);
		when(jdbcTemplate.queryForObject(anyString(), ArgumentMatchers.<RowMapper<Object>>any(), eq(userId))).thenAnswer(invocation -> {
			RowMapper<?> mapper = invocation.getArgument(1);
			ResultSet resultSet = mock(ResultSet.class);
			when(resultSet.getLong("attempt_count")).thenReturn(4L);
			when(resultSet.getBigDecimal("average_score")).thenReturn(new BigDecimal("7.13"));
			when(resultSet.getLong("normal_attempt_count")).thenReturn(3L);
			when(resultSet.getBigDecimal("normal_average_score")).thenReturn(new BigDecimal("8.05"));
			when(resultSet.getLong("review_attempt_count")).thenReturn(1L);
			when(resultSet.getBigDecimal("review_average_score")).thenReturn(new BigDecimal("4.38"));
			return mapper.mapRow(resultSet, 0);
		});
		AnalyticsService service = new AnalyticsService(jdbcTemplate);

		var overview = service.overview(userId);

		assertThat(overview.subjectCount()).isEqualTo(3);
		assertThat(overview.quizCount()).isEqualTo(5);
		assertThat(overview.completedAttemptCount()).isEqualTo(4);
		assertThat(overview.averageScore()).isEqualByComparingTo("7.13");
		assertThat(overview.normalAttemptCount()).isEqualTo(3);
		assertThat(overview.normalAverageScore()).isEqualByComparingTo("8.05");
		assertThat(overview.reviewAttemptCount()).isEqualTo(1);
		assertThat(overview.reviewAverageScore()).isEqualByComparingTo("4.38");
	}

	@Test
	void commonMistakesExcludeSoftDeletedSubjectsAndQuizzes() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		UUID userId = UUID.randomUUID();
		when(jdbcTemplate.query(anyString(), ArgumentMatchers.<RowMapper<Object>>any(), eq(userId))).thenReturn(List.of());
		AnalyticsService service = new AnalyticsService(jdbcTemplate);

		service.commonMistakes(userId);

		ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
		verify(jdbcTemplate).query(sql.capture(), ArgumentMatchers.<RowMapper<Object>>any(), eq(userId));
		assertThat(sql.getValue()).contains("s.deleted_at IS NULL", "quiz.deleted_at IS NULL");
	}
}
