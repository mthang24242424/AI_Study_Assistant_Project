package vn.studyassistant.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.web.servlet.HandlerExceptionResolver;

import vn.studyassistant.auth.security.JwtCookieAuthenticationFilter;

@Configuration
public class SecurityConfig {

	@Bean
	CookieCsrfTokenRepository csrfTokenRepository(Environment environment) {
		boolean secure = environment.acceptsProfiles(Profiles.of("prod", "production"));
		CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		repository.setHeaderName("X-XSRF-TOKEN");
		repository.setCookieCustomizer(cookie -> cookie
				.path("/")
				.sameSite("Lax")
				.secure(secure));
		return repository;
	}

	@Bean
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			JwtDecoder jwtDecoder,
			CookieCsrfTokenRepository csrfTokenRepository,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) throws Exception {
		return http
				.headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
				.csrf(csrf -> csrf
						.csrfTokenRepository(csrfTokenRepository)
						.csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
						.sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy()))
				.sessionManagement(session -> session
						.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
						.sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy()))
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
						.requestMatchers("/api/auth/register", "/api/auth/login", "/api/auth/csrf").permitAll()
						.requestMatchers("/api/integrations/google-drive/callback").permitAll()
						.requestMatchers("/api/integrations/google-drive/callback").permitAll()
						.anyRequest().authenticated())
				.exceptionHandling(exceptionHandling -> exceptionHandling
						.authenticationEntryPoint((request, response, exception) ->
								exceptionResolver.resolveException(request, response, null, exception))
						.accessDeniedHandler((request, response, exception) ->
								exceptionResolver.resolveException(request, response, null, exception)))
				.formLogin(formLogin -> formLogin.disable())
				.httpBasic(httpBasic -> httpBasic.disable())
				.logout(logout -> logout.disable())
				.addFilterBefore(
						new JwtCookieAuthenticationFilter(jwtDecoder),
						UsernamePasswordAuthenticationFilter.class)
				.build();
	}
}
