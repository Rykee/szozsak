package hu.szozsak.match;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class MatchConfig {

	/** The clock match times come from. Tests replace it to control time. */
	@Bean
	Clock matchClock() {
		return Clock.systemUTC();
	}
}
