package io.github.drewggm.fineractcopilot.portal;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.drewggm.fineractcopilot.fineract.FineractApi.Client;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Currency;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Loan;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanAccount;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanApplication;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanProduct;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Option;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Period;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Schedule;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.ScheduleEstimate;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Status;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Summary;
import io.github.drewggm.fineractcopilot.fineract.FineractClient;
import io.github.drewggm.fineractcopilot.fineract.FineractException;
import io.github.drewggm.fineractcopilot.portal.PortalViews.Application;
import io.github.drewggm.fineractcopilot.portal.PortalViews.LoanSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.mcp.annotation.McpMeta;

import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BorrowerPortalTest {

	private static final long BORROWER = 1;

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

	private static final String CALL = "resent-call-0001";

	private static final Currency COP = new Currency("COP", 0);

	private final FineractClient fineract = mock(FineractClient.class);

	private BorrowerPortal portal;

	@BeforeEach
	void setUp() {
		ZoneId bogota = ZoneId.of("America/Bogota");
		Clock clock = Clock.fixed(TODAY.atTime(12, 0).atZone(bogota).toInstant(), bogota);
		portal = new BorrowerPortal(fineract, new PortalProperties(BORROWER, bogota, "", ""), clock);
		when(fineract.loanProducts()).thenReturn(List.of(product(1, "loanProduct.active"),
				product(2, "loanProduct.inActive")));
	}

	private static LoanProduct product(long id, String status) {
		return new LoanProduct(id, "Microcredit", "Working capital", status, COP, new BigDecimal("3000000"),
				new BigDecimal("500000"), new BigDecimal("20000000"), 12, 3, 36, new BigDecimal("2.1"),
				new Option(2, "Per month"), 1, new Option(2, "Months"), new Option(1, "Equal installments"),
				new Option(0, "Declining Balance"), new Option(1, "Same as repayment period"),
				"mifos-standard-strategy");
	}

	private static Period installment(int number, LocalDate due, boolean paid) {
		BigDecimal total = new BigDecimal("475706");
		return new Period(number, due, new BigDecimal("386439"), new BigDecimal("89267"), total,
				paid ? total : BigDecimal.ZERO, paid ? BigDecimal.ZERO : total, paid);
	}

	private static Loan loan(long id, long clientId, boolean active, String externalStatus) {
		Schedule schedule = new Schedule(List.of(
				new Period(null, TODAY.minusMonths(2), null, null, BigDecimal.ZERO, null, null, null),
				installment(1, TODAY.minusMonths(1), true), installment(2, TODAY.plusMonths(1), false)));
		Summary summary = active ? new Summary(new BigDecimal("4757066"), BigDecimal.ZERO) : null;
		return new Loan(id, "00000000" + id, clientId, "Microcredit", new Status(externalStatus, active), COP,
				new BigDecimal("5000000"), 12, summary, schedule);
	}

	private static McpMeta keyed(Object key) {
		return new McpMeta(Map.of("app.tensorpass/idempotencyKey", key));
	}

	@Test
	void aLoanOfAnotherClientReadsAsNotFound() {
		when(fineract.loan(2)).thenReturn(Optional.of(loan(2, 2, true, "Active")));
		when(fineract.loan(999)).thenReturn(Optional.empty());

		assertThatIllegalArgumentException().isThrownBy(() -> portal.schedule(2))
			.withMessage("You have no loan with the id 2.");
		assertThatIllegalArgumentException().isThrownBy(() -> portal.schedule(999))
			.withMessage("You have no loan with the id 999.");
	}

	@Test
	void aLoanIdThatIsNotPositiveNeverReachesFineract() {
		assertThatIllegalArgumentException().isThrownBy(() -> portal.schedule(0));
		verify(fineract, never()).loan(any(Long.class));
	}

	@Test
	void theScheduleLeavesOutTheDisbursementRow() {
		when(fineract.loan(1)).thenReturn(Optional.of(loan(1, BORROWER, true, "Active")));

		assertThat(portal.schedule(1).installments()).extracting(PortalViews.Installment::number).containsExactly(1, 2);
	}

	@Test
	void loansAreTheConfiguredBorrowersWithTheNextInstallmentOfAnActiveLoan() {
		when(fineract.loanAccounts(BORROWER)).thenReturn(List.of(
				new LoanAccount(1), new LoanAccount(3)));
		when(fineract.loan(1)).thenReturn(Optional.of(loan(1, BORROWER, true, "Active")));
		when(fineract.loan(3)).thenReturn(Optional.of(loan(3, BORROWER, false, "Submitted and pending approval")));

		List<LoanSummary> loans = portal.loans();

		assertThat(loans.get(0).nextInstallment().number()).isEqualTo(2);
		assertThat(loans.get(0).outstanding()).isEqualByComparingTo("4757066");
		assertThat(loans.get(1).nextInstallment()).isNull();
		assertThat(loans.get(1).outstanding()).isEqualByComparingTo("0");
	}

	@Test
	void aSimulationRunsForTheConfiguredBorrowerOnTheTenantsDate() {
		when(fineract.calculateSchedule(any())).thenReturn(new ScheduleEstimate(COP, new BigDecimal("1416626"),
				new BigDecimal("6416626"), List.of()));

		assertThat(portal.simulate(1, new BigDecimal("5000000"), 24).totalRepayment()).isEqualByComparingTo("6416626");

		ArgumentCaptor<LoanApplication> sent = ArgumentCaptor.forClass(LoanApplication.class);
		verify(fineract).calculateSchedule(sent.capture());
		assertThat(sent.getValue().clientId()).isEqualTo(BORROWER);
		assertThat(sent.getValue().expectedDisbursementDate()).isEqualTo(TODAY);
		assertThat(sent.getValue().externalId()).isNull();
	}

	@Test
	void termsOutsideTheProductAreRefusedBeforeFineractSeesThem() {
		assertThatIllegalArgumentException().isThrownBy(() -> portal.simulate(1, new BigDecimal("499999"), 12))
			.withMessage("The amount must be from 500000 to 20000000 COP.");
		assertThatIllegalArgumentException().isThrownBy(() -> portal.simulate(1, new BigDecimal("20000001"), 12));
		assertThatIllegalArgumentException().isThrownBy(() -> portal.simulate(1, new BigDecimal("1000000.5"), 12))
			.withMessage("The amount takes at most 0 decimals in COP.");
		assertThatIllegalArgumentException().isThrownBy(() -> portal.simulate(1, new BigDecimal("1000000"), 2))
			.withMessage("The number of installments must be from 3 to 36.");
		assertThatIllegalArgumentException().isThrownBy(() -> portal.simulate(2, new BigDecimal("1000000"), 12))
			.withMessage("No active loan product has the id 2.");
		verify(fineract, never()).calculateSchedule(any());
	}

	@Test
	void anApplicationIsStoredUnderTheCallsIdempotencyKey() {
		when(fineract.loanByExternalId("portal-" + CALL)).thenReturn(Optional.empty());
		when(fineract.submitLoan(any())).thenReturn(7L);
		when(fineract.loan(7)).thenReturn(Optional.of(loan(7, BORROWER, false, "Submitted and pending approval")));

		Application application = portal.submitApplication(keyed(CALL), 1, new BigDecimal("2000000"), 6);

		assertThat(application.loanId()).isEqualTo(7);
		assertThat(application.status()).isEqualTo("Submitted and pending approval");
		ArgumentCaptor<LoanApplication> sent = ArgumentCaptor.forClass(LoanApplication.class);
		verify(fineract).submitLoan(sent.capture());
		assertThat(sent.getValue().externalId()).isEqualTo("portal-" + CALL);
		assertThat(sent.getValue().clientId()).isEqualTo(BORROWER);
	}

	@Test
	void aCopyOfAnApplicationAlreadyStoredGetsTheFirstAnswerWithoutASecondLoan() {
		when(fineract.loanByExternalId("portal-" + CALL))
			.thenReturn(Optional.of(loan(7, BORROWER, false, "Submitted and pending approval")));

		assertThat(portal.submitApplication(keyed(CALL), 1, new BigDecimal("2000000"), 6).loanId()).isEqualTo(7);
		verify(fineract, never()).submitLoan(any());
	}

	@Test
	void aCopyThatLosesTheRaceReadsTheLoanTheFirstCopyCreated() {
		when(fineract.loanByExternalId("portal-" + CALL)).thenReturn(Optional.empty(),
				Optional.of(loan(7, BORROWER, false, "Submitted and pending approval")));
		when(fineract.submitLoan(any())).thenThrow(
				new FineractException(HttpStatus.FORBIDDEN, "Loan with externalId is already registered."));

		assertThat(portal.submitApplication(keyed(CALL), 1, new BigDecimal("2000000"), 6).loanId()).isEqualTo(7);
	}

	@Test
	void aMalformedIdempotencyKeyIsRefused() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> portal.submitApplication(keyed("../loans/1"), 1, new BigDecimal("2000000"), 6))
			.withMessage("The call's idempotency key is not valid.");
		assertThatIllegalArgumentException()
			.isThrownBy(() -> portal.submitApplication(keyed(42), 1, new BigDecimal("2000000"), 6));
		verify(fineract, never()).loanByExternalId(any());
	}

	@Test
	void anApplicationStoredForAnotherClientIsNeverShown() {
		when(fineract.loanByExternalId("portal-" + CALL))
			.thenReturn(Optional.of(loan(8, 2, false, "Submitted and pending approval")));

		assertThatIllegalStateException()
			.isThrownBy(() -> portal.submitApplication(keyed(CALL), 1, new BigDecimal("2000000"), 6));
	}

	@Test
	void theProfileIsTheConfiguredBorrowers() {
		when(fineract.client(BORROWER)).thenReturn(new Client(
				BORROWER, "000000001", "María Fernanda Ruiz", new Status("Active", null), "Head Office",
				LocalDate.of(2026, 9, 25)));

		assertThat(portal.profile().name()).isEqualTo("María Fernanda Ruiz");
		verify(fineract).client(BORROWER);
	}

}
