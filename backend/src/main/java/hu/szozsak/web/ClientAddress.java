package hu.szozsak.web;

import jakarta.servlet.http.HttpServletRequest;

/** Where a request came from, for limits per address. */
public final class ClientAddress {

	private ClientAddress() {
	}

	/** The host nginx appends the client's address last to X-Forwarded-For; earlier entries are the client's own claims. */
	public static String of(HttpServletRequest request) {
		String forwarded = request.getHeader("X-Forwarded-For");
		if (forwarded == null || forwarded.isBlank()) {
			return request.getRemoteAddr();
		}
		String[] hops = forwarded.split(",");
		return hops[hops.length - 1].strip();
	}
}
