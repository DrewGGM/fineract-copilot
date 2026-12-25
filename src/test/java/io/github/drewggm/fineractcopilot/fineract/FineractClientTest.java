package io.github.drewggm.fineractcopilot.fineract;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;

import io.github.drewggm.fineractcopilot.fineract.FineractApi.Loan;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanApplication;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanProduct;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.restclient.test.autoconfigure.RestClientTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Fineract's answers, recorded from apache/fineract:1.16.1, read through the client.
 */
@RestClientTest(FineractClient.class)
@EnableConfigurationProperties(FineractProperties.class)
@ActiveProfiles("test")
class FineractClientTest {

	private static final String API = "http://fineract.test/fineract-provider/api/v1";

	@Autowired
	private FineractClient client;

	@Autowired
	private MockRestServiceServer fineract;

	@Autowired
	private JsonMapper json;

	@Test
	void readsALoanWithItsScheduleAsTheTenantsUser() {
		fineract.expect(requestTo(API + "/loans/1?associations=repaymentSchedule"))
			.andExpect(header("Fineract-Platform-TenantId", "default"))
			.andExpect(header("Authorization", "Basic cG9ydGFsOnRlc3Qtb25seQ=="))
			.andRespond(withSuccess(new ClassPathResource("fineract/loan-1.json"), MediaType.APPLICATION_JSON));

		Loan loan = client.loan(1).orElseThrow();

		assertThat(loan.clientId()).isEqualTo(1);
		assertThat(loan.status().isActive()).isTrue();
		assertThat(loan.summary().totalOutstanding()).isEqualByComparingTo("4757066");
		assertThat(loan.repaymentSchedule().periods().get(1).dueDate()).isEqualTo(LocalDate.of(2026, 11, 25));
		assertThat(loan.repaymentSchedule().periods().getFirst().period()).isNull();
	}

	@Test
	void aLoanFineractDoesNotKnowIsEmpty() {
		fineract.expect(requestTo(API + "/loans/external-id/portal-abc")).andRespond(withResourceNotFound());

		assertThat(client.loanByExternalId("portal-abc")).isEmpty();
	}

	@Test
	void aRefusalCarriesFineractsReasonForTheModel() throws IOException {
		LoanApplication application = application();
		fineract.expect(requestTo(API + "/loans"))
			.andExpect(method(HttpMethod.POST))
			.andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON).body("""
					{"httpStatusCode":"403","defaultUserMessage":"Errors contain reason for domain rule violation.",
					"errors":[{"defaultUserMessage":"Loan with externalId is already registered."}]}"""));

		assertThatExceptionOfType(FineractException.class).isThrownBy(() -> client.submitLoan(application))
			.withMessage("Loan with externalId is already registered.");
	}

	@Test
	void anApplicationTakesItsTermsFromTheProductAndDatesInFineractsFormat() throws IOException {
		LoanApplication application = application();
		fineract.expect(requestTo(API + "/loans?command=calculateLoanSchedule"))
			.andExpect(content().json("""
					{"clientId":1,"productId":1,"principal":5000000,"numberOfRepayments":24,"loanTermFrequency":24,
					"loanTermFrequencyType":2,"repaymentFrequencyType":2,"interestRatePerPeriod":2.1,
					"amortizationType":1,"interestType":0,"interestCalculationPeriodType":1,
					"transactionProcessingStrategyCode":"mifos-standard-strategy","loanType":"individual",
					"submittedOnDate":"2026-12-25","expectedDisbursementDate":"2026-12-25",
					"dateFormat":"yyyy-MM-dd","locale":"en"}"""))
			.andRespond(withSuccess("""
					{"currency":{"code":"COP","decimalPlaces":0},"totalPrincipalExpected":5000000,
					"totalInterestCharged":1416626,"totalRepaymentExpected":6416626,"periods":[]}""",
					MediaType.APPLICATION_JSON));

		assertThat(client.calculateSchedule(application).totalInterestCharged()).isEqualByComparingTo("1416626");
	}

	private LoanApplication application() throws IOException {
		LoanProduct product = json.readValue(new ClassPathResource("fineract/loanproducts.json").getInputStream(),
				LoanProduct[].class)[0];
		return LoanApplication.of(product, 1, new BigDecimal("5000000"), 24, LocalDate.of(2026, 12, 25), null);
	}

}
