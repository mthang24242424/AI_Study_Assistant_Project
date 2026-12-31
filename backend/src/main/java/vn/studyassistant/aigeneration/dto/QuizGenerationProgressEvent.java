package vn.studyassistant.aigeneration.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record QuizGenerationProgressEvent(
		String stage,
		String message,
		Integer percent,
		Integer completedQuestions,
		Integer targetQuestions,
		Integer batchIndex,
		Integer totalBatches,
		String batchStatus,
		String batchLabel,
		Integer batchQuestions,
		Integer batchTargetQuestions,
		Integer verifiedFixed,
		Integer verifiedRejected,
		String sampleQuestion,
		Instant timestamp) {

	public static QuizGenerationProgressEvent ofStage(
			String stage,
			String message,
			Integer percent,
			Integer completedQuestions,
			Integer targetQuestions) {
		return new QuizGenerationProgressEvent(
				stage,
				message,
				percent,
				completedQuestions,
				targetQuestions,
				null,
				null,
				null,
				null,
				null,
				null,
				null,
				null,
				null,
				Instant.now());
	}

	public static QuizGenerationProgressEvent ofStage(
			String stage,
			String message,
			Integer percent,
			Integer completedQuestions,
			Integer targetQuestions,
			Integer totalBatches) {
		return new QuizGenerationProgressEvent(
				stage,
				message,
				percent,
				completedQuestions,
				targetQuestions,
				null,
				totalBatches,
				null,
				null,
				null,
				null,
				null,
				null,
				null,
				Instant.now());
	}

	public static QuizGenerationProgressEvent ofBatch(
			String stage,
			String message,
			Integer percent,
			Integer completedQuestions,
			Integer targetQuestions,
			Integer batchIndex,
			Integer totalBatches,
			String batchStatus,
			String batchLabel,
			Integer batchQuestions,
			Integer batchTargetQuestions,
			Integer verifiedFixed,
			Integer verifiedRejected,
			String sampleQuestion) {
		return new QuizGenerationProgressEvent(
				stage,
				message,
				percent,
				completedQuestions,
				targetQuestions,
				batchIndex,
				totalBatches,
				batchStatus,
				batchLabel,
				batchQuestions,
				batchTargetQuestions,
				verifiedFixed,
				verifiedRejected,
				sampleQuestion,
				Instant.now());
	}
}
