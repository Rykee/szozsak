package hu.szozsak.security;

import hu.szozsak.account.Sessions;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Turns "Authorization: Bearer <session token>" into a signed-in player whose principal is a Player. */
final class BearerTokenFilter extends OncePerRequestFilter {

	private static final String PREFIX = "Bearer ";

	private final Sessions sessions;

	BearerTokenFilter(Sessions sessions) {
		this.sessions = sessions;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header != null && header.startsWith(PREFIX)) {
			sessions.resolve(header.substring(PREFIX.length()).strip()).ifPresent(player ->
					SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
							player, null, List.of(new SimpleGrantedAuthority("ROLE_PLAYER")))));
		}
		chain.doFilter(request, response);
	}
}
