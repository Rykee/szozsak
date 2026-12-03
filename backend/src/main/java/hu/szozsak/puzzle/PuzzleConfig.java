package hu.szozsak.puzzle;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class PuzzleConfig {

	@Bean
	PuzzleCalendar puzzleCalendar(@Value("${szozsak.zone}") ZoneId zone, @Value("${szozsak.launch-date}") LocalDate launchDate) {
		return new PuzzleCalendar(Clock.system(zone), launchDate);
	}
}
