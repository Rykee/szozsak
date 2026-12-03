package hu.szozsak.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates /api/admin/** requests that carry the configured X-Admin-Key. With no key
 * configured, no request is ever an admin.
 */
final class AdminKeyFilter extends OncePerRequestFilter {

	static final String HEADER = "X-Admin-Key";

	private final byte[] expectedDigest;

	AdminKeyFilter(String adminKey) {
		this.expectedDigest = adminKey.isBlank() ? null : sha256(adminKey);
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith("/api/admin/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String presented = request.getHeader(HEADER);
		// Comparing digests keeps the comparison constant-time regardless of the presented length.
		if (expectedDigest != null && presented != null && MessageDigest.isEqual(expectedDigest, sha256(presented))) {
			SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
					"admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
		}
		chain.doFilter(request, response);
	}

	private static byte[] sha256(String value) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
