package vn.studyassistant.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

@Configuration
public class OpenApiConfig {
	@Bean
	OpenAPI studyAssistantOpenApi() {
		return new OpenAPI().info(new Info()
				.title("AI Study Assistant API")
				.version("1.0.0")
				.description("API cho tài khoản, môn học, tài liệu, sinh đề AI, lượt thi, ôn tập, thống kê và xuất PDF."));
	}
}
