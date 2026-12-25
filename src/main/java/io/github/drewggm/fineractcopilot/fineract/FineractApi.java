package io.github.drewggm.fineractcopilot.fineract;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The parts of Fineract's REST resources the portal reads and writes. Fineract answers with many more fields; the
 * rest are ignored. Flags Fineract leaves out of some answers, such as a client's status, which has no
 * {@code active}, are wrapper types: a missing primitive fails the whole answer.
 */
public final class FineractApi {

	private FineractApi() {
	}

	public record Client(long id, String accountNo, String displayName, Status status, String officeName,
			LocalDate activationDate) {
	}

	public record Status(String value, Boolean active) {

		public boolean isActive() {
			return Boolean.TRUE.equals(active);
		}

	}

	public record Currency(String code, int decimalPlaces) {
	}

	public record Option(int id, String value) {
	}

	public record ClientAccounts(List<LoanAccount> loanAccounts) {
	}

	public record LoanAccount(long id) {
	}

	public record Loan(long id, String accountNo, long clientId, String loanProductName, Status status,
			Currency currency, BigDecimal principal, Integer numberOfRepayments, Summary summary,
			Schedule repaymentSchedule) {
	}

	public record Summary(BigDecimal totalOutstanding, BigDecimal totalOverdue) {
	}

	public record Schedule(List<Period> periods) {
	}

	/**
	 * A row of a schedule. The first row of Fineract's schedule is the disbursement and has no period number.
	 */
	public record Period(Integer period, LocalDate dueDate, BigDecimal principalDue, BigDecimal interestDue,
			BigDecimal totalDueForPeriod, BigDecimal totalPaidForPeriod, BigDecimal totalOutstandingForPeriod,
			Boolean complete) {
	}

	public record LoanProduct(long id, String name, String description, String status, Currency currency,
			BigDecimal principal, BigDecimal minPrincipal, BigDecimal maxPrincipal, Integer numberOfRepayments,
			Integer minNumberOfRepayments, Integer maxNumberOfRepayments, BigDecimal interestRatePerPeriod,
			Option interestRateFrequencyType, int repaymentEvery, Option repaymentFrequencyType,
			Option amortizationType, Option interestType, Option interestCalculationPeriodType,
			String transactionProcessingStrategyCode) {

		public boolean active() {
			return "loanProduct.active".equals(status);
		}

	}

	public record ScheduleEstimate(Currency currency, BigDecimal totalInterestCharged,
			BigDecimal totalRepaymentExpected, List<Period> periods) {
	}

	/**
	 * The body of a loan application, which Fineract also takes to calculate a schedule without saving anything.
	 * The terms come from the product, so the borrower chooses only the amount and the number of installments.
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record LoanApplication(long clientId, long productId, BigDecimal principal, int numberOfRepayments,
			int loanTermFrequency, int loanTermFrequencyType, int repaymentEvery, int repaymentFrequencyType,
			BigDecimal interestRatePerPeriod, int amortizationType, int interestType,
			int interestCalculationPeriodType, String transactionProcessingStrategyCode, String loanType,
			LocalDate submittedOnDate, LocalDate expectedDisbursementDate, String externalId, String dateFormat,
			String locale) {

		public static LoanApplication of(LoanProduct product, long clientId, BigDecimal principal,
				int numberOfRepayments, LocalDate today, String externalId) {
			return new LoanApplication(clientId, product.id(), principal, numberOfRepayments,
					numberOfRepayments * product.repaymentEvery(), product.repaymentFrequencyType().id(),
					product.repaymentEvery(), product.repaymentFrequencyType().id(), product.interestRatePerPeriod(),
					product.amortizationType().id(), product.interestType().id(),
					product.interestCalculationPeriodType().id(), product.transactionProcessingStrategyCode(),
					"individual", today, today, externalId, "yyyy-MM-dd", "en");
		}

	}

	public record Created(long loanId) {
	}

}
