package hu.szozsak.account;

/** A login provider did not answer, or answered with something we cannot read. */
public final class ProviderUnavailableException extends RuntimeException {

	public ProviderUnavailableException(Login provider, Throwable cause) {
		super(provider + " did not answer.", cause);
	}
}
