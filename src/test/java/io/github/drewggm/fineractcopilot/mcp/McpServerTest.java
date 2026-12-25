package io.github.drewggm.fineractcopilot.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.drewggm.fineractcopilot.fineract.FineractApi.Currency;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Loan;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanAccount;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Period;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Schedule;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Status;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Summary;
import io.github.drewggm.fineractcopilot.fineract.FineractClient;
import io.github.drewggm.fineractcopilot.portal.BorrowerPortal;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Talks to the running server over Streamable HTTP with the MCP Java client, as the page's client would, with
 * Fineract replaced by a mock.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class McpServerTest {

	private static final Currency COP = new Currency("COP", 0);

	@LocalServerPort
	private int port;

	@MockitoBean
	private FineractClient fineract;

	private McpSyncClient client;

	@BeforeEach
	void connect() {
		var transport = HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
			.endpoint(McpDiscoveryController.MCP_PATH)
			.build();
		client = McpClient.sync(transport).build();
		client.initialize();
	}

	@AfterEach
	void close() {
		client.closeGracefully();
	}

	private static String text(CallToolResult result) {
		return ((TextContent) result.content().getFirst()).text();
	}

	private static Loan loan(long id, long clientId) {
		BigDecimal installment = new BigDecimal("475706");
		Period next = new Period(3, LocalDate.of(2027, 1, 25), new BigDecimal("386439"), new BigDecimal("89267"),
				installment, BigDecimal.ZERO, installment, false);
		return new Loan(id, "00000000" + id, clientId, "Microcredit", new Status("Active", true), COP,
				new BigDecimal("5000000"), 12, new Summary(new BigDecimal("4757066"), BigDecimal.ZERO),
				new Schedule(List.of(next)));
	}

	@Test
	void everyToolReadsOnlyButTheApplication() {
		Map<String, Tool> tools = client.listTools()
			.tools()
			.stream()
			.collect(Collectors.toMap(Tool::name, Function.identity()));

		assertThat(tools).containsOnlyKeys("get_my_profile", "list_my_loans", "get_loan_schedule",
				"list_loan_products", "simulate_loan", BorrowerPortal.SUBMIT_LOAN_APPLICATION);
		tools.forEach((name, tool) -> assertThat(tool.annotations().readOnlyHint()).as(name)
			.isEqualTo(!name.equals(BorrowerPortal.SUBMIT_LOAN_APPLICATION)));
		assertThat(tools.get("get_loan_schedule").inputSchema()).extractingByKey("properties")
			.asInstanceOf(InstanceOfAssertFactories.MAP)
			.containsOnlyKeys("loanId");
	}

	@Test
	void listsTheBorrowersLoansWithWhatTheyOwe() {
		when(fineract.loanAccounts(1)).thenReturn(List.of(new LoanAccount(1)));
		when(fineract.loan(1)).thenReturn(Optional.of(loan(1, 1)));

		CallToolResult result = client.callTool(CallToolRequest.builder().name("list_my_loans").build());

		assertThat(result.isError()).isFalse();
		assertThat(text(result)).contains("\"outstanding\":4757066").contains("\"dueDate\":\"2027-01-25\"");
	}

	@Test
	void anotherClientsLoanIsAToolErrorWithNoneOfItsData() {
		when(fineract.loan(2)).thenReturn(Optional.of(loan(2, 2)));

		CallToolResult result = client.callTool(
				CallToolRequest.builder().name("get_loan_schedule").arguments(Map.of("loanId", 2)).build());

		assertThat(result.isError()).isTrue();
		assertThat(text(result)).contains("You have no loan with the id 2.").doesNotContain("4757066");
	}

}
