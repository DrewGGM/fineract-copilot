package io.github.drewggm.fineractcopilot.portal;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import io.github.drewggm.fineractcopilot.fineract.FineractApi.Client;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Loan;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanApplication;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanProduct;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.ScheduleEstimate;
import io.github.drewggm.fineractcopilot.fineract.FineractClient;
import io.github.drewggm.fineractcopilot.fineract.FineractException;
import io.github.drewggm.fineractcopilot.portal.PortalViews.Application;
import io.github.drewggm.fineractcopilot.portal.PortalViews.BorrowerProfile;
import io.github.drewggm.fineractcopilot.portal.PortalViews.Installment;
import io.github.drewggm.fineractcopilot.portal.PortalViews.LoanSchedule;
import io.github.drewggm.fineractcopilot.portal.PortalViews.LoanSummary;
import io.github.drewggm.fineractcopilot.portal.PortalViews.ProductOffer;
import io.github.drewggm.fineractcopilot.portal.PortalViews.Simulation;

import org.springframework.ai.mcp.annotation.McpMeta;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The borrower's self-service operations, served to the portal page and, as MCP tools, to the chat. Every operation
 * reads or writes the one Fineract client the portal is configured for: no tool takes a client id, and a loan of
 * anyone else reads as not found. The MCP endpoint is reachable without the page, so each argument is checked here
 * before Fineract sees it.
 */
@Service
public class BorrowerPortal {

	public static final String SUBMIT_LOAN_APPLICATION = "submit_loan_application";

	// The AI Connect client may send one key per call in _meta, the same on every copy the browser resends.
	static final String IDEMPOTENCY_KEY_META = "app.tensorpass/idempotencyKey";

	// Fineract keeps a loan's external id unique, so a key stored there makes a resent application a duplicate
	// Fineract itself refuses. The key must fit the column and read safely in a URL path.
	private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9_-]{8,64}");

	private static final String EXTERNAL_ID_PREFIX = "portal-";

	private final FineractClient fineract;

	private final long clientId;

	private final Clock clock;

	// Fineract dates loans by the tenant's calendar, so "today" is read in the tenant's time zone.
	@Autowired
	public BorrowerPortal(FineractClient fineract, PortalProperties properties) {
		this(fineract, properties, Clock.system(properties.timeZone()));
	}

	BorrowerPortal(FineractClient fineract, PortalProperties properties, Clock clock) {
		this.fineract = fineract;
		this.clientId = properties.clientId();
		this.clock = clock;
	}

	@McpTool(name = "get_my_profile", title = "Your profile",
			description = "The signed in borrower's name, account number, status, office and the date they became "
					+ "a client.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	public BorrowerProfile profile() {
		Client client = fineract.client(clientId);
		return new BorrowerProfile(client.id(), client.accountNo(), client.displayName(), client.status().value(),
				client.officeName(), client.activationDate());
	}

	@McpTool(name = "list_my_loans", title = "Your loans",
			description = "Every loan of the signed in borrower with its status, the amount still owed, the amount "
					+ "overdue and the next installment due. Use it for questions such as how much do I owe or when "
					+ "is my next payment. Amounts are in the loan's currency.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	public List<LoanSummary> loans() {
		return fineract.loanAccounts(clientId)
			.stream()
			.map(account -> fineract.loan(account.id())
				.orElseThrow(() -> new IllegalStateException("Fineract could not read loan " + account.id() + ".")))
			.map(BorrowerPortal::summary)
			.toList();
	}

	@McpTool(name = "get_loan_schedule", title = "Repayment schedule",
			description = "The repayment schedule of one of the signed in borrower's loans: each installment's due "
					+ "date, principal, interest, total, amount paid and amount still owed.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	public LoanSchedule schedule(
			@McpToolParam(description = "The loan's id, as list_my_loans gives it.") long loanId) {
		Loan loan = ownLoan(loanId);
		return new LoanSchedule(loan.id(), loan.accountNo(), loan.loanProductName(), loan.currency().code(),
				outstanding(loan), overdue(loan), Installment.of(loan.repaymentSchedule().periods()));
	}

	@McpTool(name = "list_loan_products", title = "Loan products",
			description = "The loan products the borrower can apply for, with their currency, the smallest and "
					+ "largest amount, the fewest and most installments and the interest rate.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	public List<ProductOffer> products() {
		return fineract.loanProducts()
			.stream()
			.filter(LoanProduct::active)
			.map(product -> new ProductOffer(product.id(), product.name(), product.description(),
					product.currency().code(), minPrincipal(product), maxPrincipal(product), minInstallments(product),
					maxInstallments(product), product.interestRatePerPeriod(),
					product.interestRateFrequencyType().value(), product.repaymentFrequencyType().value()))
			.toList();
	}

	@McpTool(name = "simulate_loan", title = "Loan simulation",
			description = "Calculates, without saving anything, the installments, total interest and total to repay "
					+ "of a loan of one product for an amount and a number of installments, disbursed today. Call "
					+ "list_loan_products first for the product id and its limits.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	public Simulation simulate(
			@McpToolParam(description = "The loan product's id, as list_loan_products gives it.") long productId,
			@McpToolParam(description = "The amount to borrow, in the product's currency, such as 5000000.")
			BigDecimal principal,
			@McpToolParam(description = "How many installments, within the product's limits.")
			int numberOfInstallments) {
		LoanProduct product = checkedTerms(productId, principal, numberOfInstallments);
		ScheduleEstimate estimate = fineract.calculateSchedule(
				LoanApplication.of(product, clientId, principal, numberOfInstallments, LocalDate.now(clock), null));
		return new Simulation(product.id(), product.name(), estimate.currency().code(), principal,
				numberOfInstallments, product.interestRatePerPeriod(), estimate.totalInterestCharged(),
				estimate.totalRepaymentExpected(), Installment.of(estimate.periods()));
	}

	@McpTool(name = SUBMIT_LOAN_APPLICATION, title = "Loan application",
			description = "Submits a loan application for the signed in borrower, which the institution's staff "
					+ "then approve or reject. It creates a loan in Fineract, so call it only when the borrower asks "
					+ "to apply, after a simulation with the same terms.",
			annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false,
					openWorldHint = false))
	public Application submitApplication(McpMeta meta,
			@McpToolParam(description = "The loan product's id, as list_loan_products gives it.") long productId,
			@McpToolParam(description = "The amount to borrow, in the product's currency.") BigDecimal principal,
			@McpToolParam(description = "How many installments, within the product's limits.")
			int numberOfInstallments) {
		String externalId = EXTERNAL_ID_PREFIX + idempotencyKey(meta);
		Loan earlier = fineract.loanByExternalId(externalId).orElse(null);
		if (earlier == null) {
			LoanProduct product = checkedTerms(productId, principal, numberOfInstallments);
			LoanApplication application = LoanApplication.of(product, clientId, principal, numberOfInstallments,
					LocalDate.now(clock), externalId);
			earlier = submitOnce(application, externalId);
		}
		if (earlier.clientId() != clientId) {
			throw new IllegalStateException("The application could not be read back.");
		}
		return new Application(earlier.id(), earlier.accountNo(), earlier.loanProductName(), earlier.status().value(),
				earlier.principal(), earlier.numberOfRepayments());
	}

	// A copy of the call that the browser sent at the same moment may have created the loan between the lookup and
	// this request, so a refusal is checked against the external id before it counts as one.
	private Loan submitOnce(LoanApplication application, String externalId) {
		try {
			return fineract.loan(fineract.submitLoan(application))
				.orElseThrow(() -> new IllegalStateException("The application could not be read back."));
		}
		catch (FineractException refused) {
			return fineract.loanByExternalId(externalId).orElseThrow(() -> refused);
		}
	}

	private Loan ownLoan(long loanId) {
		if (loanId <= 0) {
			throw new IllegalArgumentException("loanId must be a loan id from list_my_loans.");
		}
		return fineract.loan(loanId)
			.filter(loan -> loan.clientId() == clientId)
			.orElseThrow(() -> new IllegalArgumentException("You have no loan with the id " + loanId + "."));
	}

	private LoanProduct checkedTerms(long productId, BigDecimal principal, int numberOfInstallments) {
		LoanProduct product = fineract.loanProducts()
			.stream()
			.filter(candidate -> candidate.id() == productId && candidate.active())
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("No active loan product has the id " + productId + "."));
		String currency = product.currency().code();
		if (principal == null || principal.compareTo(minPrincipal(product)) < 0
				|| principal.compareTo(maxPrincipal(product)) > 0) {
			throw new IllegalArgumentException("The amount must be from " + plain(minPrincipal(product)) + " to "
					+ plain(maxPrincipal(product)) + " " + currency + ".");
		}
		if (principal.stripTrailingZeros().scale() > product.currency().decimalPlaces()) {
			throw new IllegalArgumentException("The amount takes at most " + product.currency().decimalPlaces()
					+ " decimals in " + currency + ".");
		}
		if (numberOfInstallments < minInstallments(product) || numberOfInstallments > maxInstallments(product)) {
			throw new IllegalArgumentException("The number of installments must be from " + minInstallments(product)
					+ " to " + maxInstallments(product) + ".");
		}
		return product;
	}

	// A product without a limit takes only its default value: the portal never offers terms the institution did not
	// set.
	private static BigDecimal minPrincipal(LoanProduct product) {
		return Objects.requireNonNullElse(product.minPrincipal(), product.principal());
	}

	private static BigDecimal maxPrincipal(LoanProduct product) {
		return Objects.requireNonNullElse(product.maxPrincipal(), product.principal());
	}

	private static int minInstallments(LoanProduct product) {
		return Objects.requireNonNullElse(product.minNumberOfRepayments(), product.numberOfRepayments());
	}

	private static int maxInstallments(LoanProduct product) {
		return Objects.requireNonNullElse(product.maxNumberOfRepayments(), product.numberOfRepayments());
	}

	private static String plain(BigDecimal amount) {
		return amount.stripTrailingZeros().toPlainString();
	}

	// A caller other than the AI Connect client, such as curl, may send no key: each of its calls is a new one.
	private static String idempotencyKey(McpMeta meta) {
		Object key = meta == null ? null : meta.get(IDEMPOTENCY_KEY_META);
		if (key == null) {
			return UUID.randomUUID().toString();
		}
		if (!(key instanceof String text) || !IDEMPOTENCY_KEY.matcher(text).matches()) {
			throw new IllegalArgumentException("The call's idempotency key is not valid.");
		}
		return text;
	}

	// Only a disbursed loan has an installment to pay: the schedule of one waiting for approval is a projection.
	private static LoanSummary summary(Loan loan) {
		Installment next = !loan.status().isActive() ? null : Installment.of(loan.repaymentSchedule().periods())
			.stream()
			.filter(installment -> !installment.paidOff())
			.findFirst()
			.orElse(null);
		return new LoanSummary(loan.id(), loan.accountNo(), loan.loanProductName(), loan.status().value(),
				loan.currency().code(), loan.principal(), outstanding(loan), overdue(loan), next);
	}

	// A loan that waits for approval has no summary yet: it owes nothing until it is disbursed.
	private static BigDecimal outstanding(Loan loan) {
		return loan.summary() == null ? BigDecimal.ZERO : loan.summary().totalOutstanding();
	}

	private static BigDecimal overdue(Loan loan) {
		return loan.summary() == null ? BigDecimal.ZERO : loan.summary().totalOverdue();
	}

}
