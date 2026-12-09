package hu.szozsak.security;

import hu.szozsak.account.Sessions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

	private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, @Value("${szozsak.admin-key:}") String adminKey, Sessions sessions)
			throws Exception {
		if (adminKey.isBlank()) {
			log.warn("szozsak.admin-key is not set. The admin API rejects every request.");
		}
		return http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.addFilterBefore(new AdminKeyFilter(adminKey), UsernamePasswordAuthenticationFilter.class)
				.addFilterBefore(new BearerTokenFilter(sessions), UsernamePasswordAuthenticationFilter.class)
				.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/actuator/health").permitAll()
						.requestMatchers("/api/admin/**").hasRole("ADMIN")
						.requestMatchers("/api/auth/**", "/api/legal/*", "/api/client-errors").permitAll()
						.requestMatchers("/api/me", "/api/puzzle/**", "/api/stats", "/api/matches/**", "/api/leaderboard/*").hasRole("PLAYER")
						.requestMatchers("/error").permitAll()
						.anyRequest().denyAll())
				.build();
	}

	/** Players sign in through Sessions, not Spring's user store. This stops Spring Boot from generating a default user. */
	@Bean
	UserDetailsService noPasswordUsers() {
		return new InMemoryUserDetailsManager();
	}
}
