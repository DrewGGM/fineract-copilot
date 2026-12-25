package io.github.drewggm.fineractcopilot.mcp;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.List;

import io.github.drewggm.fineractcopilot.portal.PortalProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * What a browser on another origin needs before it can call the MCP server, and the 403 the MCP specification asks
 * of a server for a request whose Origin it does not allow. No request to the server carries credentials: the
 * AI Connect client sends none and the server sets no cookie, so an allow list of {@code *} is answered with
 * {@code *}.
 */
@Component
public class McpCorsFilter extends OncePerRequestFilter {

	// A preflight's answer is kept 10 minutes, since every JSON POST of the client is preflighted.
	static final String PREFLIGHT_MAX_AGE_SECONDS = "600";

	private final List<String> allowList;

	public McpCorsFilter(PortalProperties properties) {
		String allowed = properties.allowedOrigin() == null ? "" : properties.allowedOrigin();
		this.allowList = Arrays.stream(allowed.split(",")).map(String::trim).filter(item -> !item.isEmpty()).toList();
	}

	// The path as the MCP endpoint's router sees it, decoded and without ;parameters, so that /api/mcp;x=1 cannot
	// reach the transport around this filter.
	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !McpDiscoveryController.MCP_PATH.equals(UrlPathHelper.defaultInstance.getPathWithinApplication(request));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String origin = request.getHeader("Origin");
		if (origin != null && !ownOrigin(request, origin) && !allowed(origin)) {
			response.setStatus(HttpServletResponse.SC_FORBIDDEN);
			return;
		}
		if (origin != null && allowed(origin)) {
			writeCorsHeaders(response, origin, request.getHeader("Access-Control-Request-Headers"));
		}
		if ("OPTIONS".equals(request.getMethod())) {
			response.setStatus(HttpServletResponse.SC_NO_CONTENT);
			return;
		}
		if (!"POST".equals(request.getMethod())) {
			response.setHeader("Allow", "POST, OPTIONS");
			response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
			return;
		}
		chain.doFilter(request, response);
	}

	private boolean allowed(String origin) {
		return allowList.contains("*") || allowList.contains(origin);
	}

	// The page this server serves calls the MCP endpoint from the server's own origin: the origin names the host and
	// port the request reached. A proxy in front of the server may name another host, so the browser's
	// Sec-Fetch-Site counts as well.
	private static boolean ownOrigin(HttpServletRequest request, String origin) {
		if ("same-origin".equals(request.getHeader("Sec-Fetch-Site"))) {
			return true;
		}
		try {
			URI uri = URI.create(origin);
			int port = uri.getPort() != -1 ? uri.getPort() : "https".equals(uri.getScheme()) ? 443 : 80;
			return request.getServerName().equalsIgnoreCase(uri.getHost()) && request.getServerPort() == port;
		}
		catch (IllegalArgumentException malformed) {
			return false;
		}
	}

	// The preflight names the headers the client will send, and they are allowed as named: the MCP revision of
	// 2026-07-28 adds mcp-method, mcp-name and an Mcp-Param header per marked argument, so a fixed list would block
	// the client's first request.
	private void writeCorsHeaders(HttpServletResponse response, String origin, String requestedHeaders) {
		boolean anyOrigin = allowList.contains("*");
		response.setHeader("Access-Control-Allow-Origin", anyOrigin ? "*" : origin);
		if (!anyOrigin) {
			response.setHeader("Vary", "Origin");
		}
		response.setHeader("Access-Control-Allow-Methods", "POST");
		if (requestedHeaders != null) {
			response.setHeader("Access-Control-Allow-Headers", requestedHeaders);
		}
		response.setHeader("Access-Control-Max-Age", PREFLIGHT_MAX_AGE_SECONDS);
		// The client reads the session it is given from this header of the answer.
		response.setHeader("Access-Control-Expose-Headers", "mcp-session-id");
	}

}
