package vn.studyassistant.analytics.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;

import vn.studyassistant.analytics.dto.AnalyticsOverviewResponse;
import vn.studyassistant.analytics.dto.AnalyticsProgressPoint;
import vn.studyassistant.analytics.dto.AnalyticsSubjectResponse;
import vn.studyassistant.analytics.dto.CommonMistakeResponse;
import vn.studyassistant.analytics.service.AnalyticsService;

@RestController
@Tag(name = "07. Thống kê")
public class AnalyticsController {
	private final AnalyticsService analyticsService;

	public AnalyticsController(AnalyticsService analyticsService) {
		this.analyticsService = analyticsService;
	}

	@GetMapping("/api/analytics/overview")
	public AnalyticsOverviewResponse overview(@AuthenticationPrincipal Jwt jwt) {
		return analyticsService.overview(userId(jwt));
	}

	@GetMapping("/api/analytics/progress")
	public List<AnalyticsProgressPoint> progress(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) UUID subjectId,
			@RequestParam(required = false) String attemptType) {
		return analyticsService.progress(userId(jwt), subjectId, attemptType);
	}

	@GetMapping("/api/analytics/subjects/{id}")
	public AnalyticsSubjectResponse subject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return analyticsService.subject(userId(jwt), id);
	}

	@GetMapping("/api/analytics/common-mistakes")
	public List<CommonMistakeResponse> commonMistakes(@AuthenticationPrincipal Jwt jwt) {
		return analyticsService.commonMistakes(userId(jwt));
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
