package io.github.drewggm.fineractcopilot.mcp;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class McpDiscoveryTest {

	@Autowired
	private MockMvc mvc;

	// The Angular page lives in web/, beside this module, and Maven runs the tests from the module's folder.
	@Test
	void thePageLinksTheServerCardAndPointsTheChatAtTheMcpEndpoint() throws IOException {
		String page = Files.readString(Path.of("web/src/index.html"));
		String chat = Files.readString(Path.of("web/src/app/app.html"));

		assertThat(page).contains("<link rel=\"mcp\" href=\"" + McpDiscoveryController.SERVER_CARD_PATH + "\">");
		assertThat(chat).contains("mcp=\"" + McpDiscoveryController.MCP_PATH + "\"");
	}

	@Test
	void theServerCardGivesTheFullStreamableHttpAddress() throws Exception {
		mvc.perform(get(McpDiscoveryController.SERVER_CARD_PATH).header("Host", "shop.example")
			.accept(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(McpDiscoveryController.SERVER_CARD_TYPE))
			.andExpect(jsonPath("$.remotes[0].type").value("streamable-http"))
			.andExpect(jsonPath("$.remotes[0].url").value("http://shop.example/api/mcp"));
	}

	@Test
	void theAiCatalogLinksTheServerCard() throws Exception {
		mvc.perform(get("/.well-known/ai-catalog.json").accept(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith("application/ai-catalog+json"))
			.andExpect(jsonPath("$.entries[0].type").value(McpDiscoveryController.SERVER_CARD_TYPE))
			.andExpect(jsonPath("$.entries[0].url").value(McpDiscoveryController.SERVER_CARD_PATH));
	}

}
