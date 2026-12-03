package hu.szozsak.security;

import hu.szozsak.discord.DiscordClient;
import hu.szozsak.discord.DiscordUnavailableException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Turns "Authorization: Bearer <discord token>" into a player whose principal is a DiscordUserId. */
final class BearerTokenFilter extends OncePerRequestFilter {

	private static final String PREFIX = "Bearer ";

	private final DiscordClient discord;

	BearerTokenFilter(DiscordClient discord) {
		this.discord = discord;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header != null && header.startsWith(PREFIX)) {
			try {
				discord.resolve(header.substring(PREFIX.length()).strip()).ifPresent(user ->
						SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
								user, null, List.of(new SimpleGrantedAuthority("ROLE_PLAYER")))));
			} catch (DiscordUnavailableException e) {
				response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
				response.setContentType(MediaType.APPLICATION_JSON_VALUE);
				response.getWriter().write("{\"code\":\"DISCORD_UNAVAILABLE\",\"message\":\"A Discord nem válaszol.\"}");
				return;
			}
		}
		chain.doFilter(request, response);
	}
}
