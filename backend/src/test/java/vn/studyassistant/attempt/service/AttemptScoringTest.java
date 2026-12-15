package vn.studyassistant.attempt.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AttemptScoringTest {
	@Test
	void calculatesTenPointScoreAndRoundsHalfUpToTwoDecimals() {
		assertThat(AttemptEngineService.calculateScore(0, 3)).isEqualByComparingTo("0.00");
		assertThat(AttemptEngineService.calculateScore(1, 3)).isEqualByComparingTo("3.33");
		assertThat(AttemptEngineService.calculateScore(2, 3)).isEqualByComparingTo("6.67");
		assertThat(AttemptEngineService.calculateScore(3, 3)).isEqualByComparingTo("10.00");
	}
}
