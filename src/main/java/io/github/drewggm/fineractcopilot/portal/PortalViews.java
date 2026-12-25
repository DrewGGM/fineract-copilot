package io.github.drewggm.fineractcopilot.portal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import io.github.drewggm.fineractcopilot.fineract.FineractApi.Period;

/**
 * What the portal page and the chat's model read: the borrower's data in plain names, with amounts in the loan's
 * currency.
 */
public final class PortalViews {

	private PortalViews() {
	}

	public record BorrowerProfile(long clientId, String accountNo, String name, String status, String office,
			LocalDate memberSince) {
	}

	public record LoanSummary(long loanId, String accountNo, String product, String status, String currency,
			BigDecimal principal, BigDecimal outstanding, BigDecimal overdue, Installment nextInstallment) {
	}

	public record LoanSchedule(long loanId, String accountNo, String product, String currency,
			BigDecimal outstanding, BigDecimal overdue, List<Installment> installments) {
	}

	public record Installment(int number, LocalDate dueDate, BigDecimal principal, BigDecimal interest,
			BigDecimal total, BigDecimal paid, BigDecimal outstanding, boolean paidOff) {

		// Fineract's schedule opens with the disbursement row, which has no installment number.
		static List<Installment> of(List<Period> periods) {
			return periods == null ? List.of() : periods.stream()
				.filter(period -> period.period() != null)
				.map(period -> new Installment(period.period(), period.dueDate(), period.principalDue(),
						period.interestDue(), period.totalDueForPeriod(),
						Objects.requireNonNullElse(period.totalPaidForPeriod(), BigDecimal.ZERO),
						Objects.requireNonNullElse(period.totalOutstandingForPeriod(), period.totalDueForPeriod()),
						Boolean.TRUE.equals(period.complete())))
				.toList();
		}

	}

	public record ProductOffer(long productId, String name, String description, String currency,
			BigDecimal minPrincipal, BigDecimal maxPrincipal, int minInstallments, int maxInstallments,
			BigDecimal interestRatePerPeriod, String interestRateFrequency, String repaymentFrequency) {
	}

	public record Simulation(long productId, String product, String currency, BigDecimal principal,
			int numberOfInstallments, BigDecimal interestRatePerPeriod, BigDecimal totalInterest,
			BigDecimal totalRepayment, List<Installment> installments) {
	}

	public record Application(long loanId, String accountNo, String product, String status, BigDecimal principal,
			int numberOfInstallments) {
	}

	public record Portal(BorrowerProfile borrower, List<LoanSummary> loans) {
	}

}
