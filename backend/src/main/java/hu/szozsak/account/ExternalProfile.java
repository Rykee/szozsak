package hu.szozsak.account;

/** Who someone is at a login provider: the provider's stable id for them, and the name they go by there. */
public record ExternalProfile(Login provider, String subject, String name) {

	public ExternalProfile {
		if (provider == Login.PASSWORD) {
			throw new IllegalArgumentException("A password is not an external login.");
		}
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("A provider always names its user.");
		}
	}
}
