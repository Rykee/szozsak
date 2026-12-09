package hu.szozsak.web;

import static org.assertj.core.api.Assertions.assertThat;

import hu.szozsak.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(properties = "szozsak.legal.contact=szozsak@example.com <test>")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LegalPagesTest {

	@Autowired
	MockMvcTester mvc;

	@Test
	void servesTheTermsWithoutLogin() {
		assertThat(mvc.get().uri("/api/legal/terms")).hasStatusOk()
				.hasContentType("text/html;charset=UTF-8")
				.bodyText().contains("Felhasználási feltételek", "Terms of Service", "szozsak@example.com &lt;test&gt;")
				.doesNotContain("{{contact}}");
	}

	@Test
	void servesThePrivacyPolicyWithoutLogin() {
		assertThat(mvc.get().uri("/api/legal/privacy")).hasStatusOk()
				.bodyText().contains("Adatkezelési tájékoztató", "Privacy Policy", "bcrypt", "180 nap", "180 days", "NAIH", "Hibajelentések", "Error reports", "30 napig", "30 days");
	}

	@Test
	void servesHowToDeleteAnAccountWithoutLogin() {
		assertThat(mvc.get().uri("/api/legal/delete")).hasStatusOk()
				.bodyText().contains("Fiók törlése", "Deleting your account", "szozsak@example.com &lt;test&gt;");
	}

	@Test
	void unknownPagesAreNotFound() {
		assertThat(mvc.get().uri("/api/legal/cookies")).hasStatus(404);
	}
}
