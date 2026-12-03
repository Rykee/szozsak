package hu.szozsak.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LegalPagesWithoutContactTest {

	@Test
	void aBlankContactLeavesTheContactSectionOut() {
		var controller = new LegalController("");
		String html = controller.page("privacy").getBody();
		assertThat(html).doesNotContain("{{contact}}", "Kapcsolat", "<h2>Contact</h2>").contains("Privacy Policy");
	}
}
