package io.github.drewggm.fineractcopilot.portal;

import java.time.LocalDate;
import java.util.List;

import io.github.drewggm.fineractcopilot.fineract.FineractApi.Client;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Status;
import io.github.drewggm.fineractcopilot.fineract.FineractClient;
import io.github.drewggm.fineractcopilot.fineract.FineractException;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "portal.site-key=tpk_test")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PortalControllerTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private FineractClient fineract;

	@Test
	void thePageReadsTheBorrowerAndTheirLoans() throws Exception {
		when(fineract.client(1)).thenReturn(new Client(1, "000000001", "Test Borrower", new Status("Active", null),
				"Head Office", LocalDate.of(2026, 9, 25)));
		when(fineract.loanAccounts(1)).thenReturn(List.of());

		mvc.perform(get("/api/portal"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.borrower.name").value("Test Borrower"))
			.andExpect(jsonPath("$.borrower.memberSince").value("2026-09-25"))
			.andExpect(jsonPath("$.loans").isEmpty());
	}

	@Test
	void aFineractFailureIsA502WithFineractsReason() throws Exception {
		when(fineract.client(1)).thenThrow(
				new FineractException(HttpStatus.SERVICE_UNAVAILABLE, "Fineract is not reachable right now."));

		mvc.perform(get("/api/portal"))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.detail").value("Fineract is not reachable right now."));
	}

	@Test
	void thePageGetsTheSiteKeyFromTheEnvironment() throws Exception {
		mvc.perform(get("/api/config")).andExpect(jsonPath("$.siteKey").value("tpk_test"));
	}

}
