package io.github.drewggm.fineractcopilot.mcp;

import java.net.URI;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The answers to a browser on another origin, as the AI Connect web components example gives them.
 */
@SpringBootTest(properties = "portal.allowed-origin=https://mysite.example")
@ActiveProfiles("test")
@AutoConfigureMockMvc
class McpCorsFilterTest {

	private static final String SITE = "https://mysite.example";

	// The headers the AI Connect client names in the preflight of its 2026-07-28 version probe.
	private static final String PROBE_HEADERS = "content-type,mcp-method,mcp-protocol-version";

	private static final String INITIALIZE = """
			{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25",
			"capabilities":{},"clientInfo":{"name":"test","version":"1"}}}""";

	@Autowired
	private MockMvc mvc;

	@Test
	void aPreflightFromAnAllowedSiteIs204AndAllowsTheHeadersItNames() throws Exception {
		mvc.perform(options(McpDiscoveryController.MCP_PATH)
			.header("Origin", SITE)
			.header("Access-Control-Request-Method", "POST")
			.header("Access-Control-Request-Headers", PROBE_HEADERS))
			.andExpect(status().isNoContent())
			.andExpect(header().string("Access-Control-Allow-Origin", SITE))
			.andExpect(header().string("Access-Control-Allow-Methods", "POST"))
			.andExpect(header().string("Access-Control-Allow-Headers", PROBE_HEADERS))
			.andExpect(header().string("Access-Control-Max-Age", McpCorsFilter.PREFLIGHT_MAX_AGE_SECONDS))
			.andExpect(header().string("Access-Control-Expose-Headers", "mcp-session-id"))
			.andExpect(header().string("Vary", "Origin"));
	}

	@Test
	void aSiteOutsideTheListIsRefusedWith403() throws Exception {
		mvc.perform(options(McpDiscoveryController.MCP_PATH).header("Origin", "https://other.example"))
			.andExpect(status().isForbidden())
			.andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
		mvc.perform(post(McpDiscoveryController.MCP_PATH).header("Origin", "https://other.example")
			.contentType(MediaType.APPLICATION_JSON)
			.content(INITIALIZE))
			.andExpect(status().isForbidden());
	}

	// A form or a no-cors fetch from another site needs no preflight, so the 403 must hold for every spelling of the
	// path the router still matches.
	@Test
	void aPathWithParametersOrEncodingIsCheckedToo() throws Exception {
		for (String path : new String[] { "/api/mcp;x=1", "/api/%6Dcp" }) {
			mvc.perform(post(URI.create(path)).header("Origin", "https://other.example")
				.contentType(MediaType.TEXT_PLAIN)
				.content(INITIALIZE))
				.andExpect(status().isForbidden());
		}
	}

	@Test
	void theServersOwnPageAndAllowedSitesReachTheTransport() throws Exception {
		mvc.perform(post(McpDiscoveryController.MCP_PATH).header("Origin", "http://localhost")
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.contentType(MediaType.APPLICATION_JSON)
			.content(INITIALIZE))
			.andExpect(status().isOk())
			.andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
		mvc.perform(post(McpDiscoveryController.MCP_PATH).header("Origin", SITE)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.contentType(MediaType.APPLICATION_JSON)
			.content(INITIALIZE))
			.andExpect(status().isOk())
			.andExpect(header().string("Access-Control-Allow-Origin", SITE));
	}

	@Test
	void aMethodOtherThanPostIs405() throws Exception {
		mvc.perform(get(McpDiscoveryController.MCP_PATH))
			.andExpect(status().isMethodNotAllowed())
			.andExpect(header().string("Allow", "POST, OPTIONS"));
	}

}
