package vn.studyassistant.aigeneration.service;

import vn.studyassistant.aigeneration.dto.QuizGenerationProgressEvent;

@FunctionalInterface
public interface GenerationProgressListener {
	GenerationProgressListener NOOP = event -> {
	};

	void onProgress(QuizGenerationProgressEvent event);
}
