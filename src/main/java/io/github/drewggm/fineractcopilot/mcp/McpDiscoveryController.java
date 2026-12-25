package io.github.drewggm.fineractcopilot.mcp;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Publishes the MCP Server Card and the AI Catalog (SEP-2127), so an app that opens the page, such as the
 * TensorPass app, finds the MCP endpoint with nothing to configure. The page links the card with
 * {@code <link rel="mcp">}. Both documents are served whatever the request's Accept header names.
 */
@RestController
public class McpDiscoveryController {

	public static final String MCP_PATH = "/api/mcp";

	static final String SERVER_CARD_PATH = "/mcp/server-card";

	static final String SERVER_CARD_TYPE = "application/mcp-server-card+json";

	private static final String SERVER_CARD_SCHEMA =
			"https://static.modelcontextprotocol.io/schemas/v1/server-card.schema.json";

	private final String name;

	private final String version;

	McpDiscoveryController(@Value("${spring.ai.mcp.server.name}") String name,
			@Value("${spring.ai.mcp.server.version}") String version) {
		this.name = name;
		this.version = version;
	}

	// The card gives the endpoint's full address, built from the request.
	@GetMapping(SERVER_CARD_PATH)
	ResponseEntity<Map<String, Object>> serverCard(HttpServletRequest request) {
		String endpoint = ServletUriComponentsBuilder.fromContextPath(request).path(MCP_PATH).toUriString();
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(SERVER_CARD_TYPE))
			.body(Map.of(
					"$schema", SERVER_CARD_SCHEMA,
					"name", name,
					"title", "Borrower portal",
					"version", version,
					"description", "Read the signed in borrower's loans in Apache Fineract, simulate a loan and apply for one.",
					"remotes", List.of(Map.of("type", "streamable-http", "url", endpoint))));
	}

	@GetMapping("/.well-known/ai-catalog.json")
	ResponseEntity<Map<String, Object>> aiCatalog() {
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType("application/ai-catalog+json"))
			.body(Map.of(
					"specVersion", "1.0",
					"entries", List.of(Map.of(
							"identifier", "urn:air:" + name + ":mcp:catalog",
							"type", SERVER_CARD_TYPE,
							"url", SERVER_CARD_PATH))));
	}

}
