package hu.szozsak;

import org.springframework.boot.SpringApplication;

public class TestSzozsakApplication {

	public static void main(String[] args) {
		SpringApplication.from(SzozsakApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
