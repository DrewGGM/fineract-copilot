package io.github.drewggm.fineractcopilot.fineract;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import io.github.drewggm.fineractcopilot.fineract.FineractApi.Client;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.ClientAccounts;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Created;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.Loan;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanAccount;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanApplication;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.LoanProduct;
import io.github.drewggm.fineractcopilot.fineract.FineractApi.ScheduleEstimate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Calls Fineract's REST API as one configured user of one tenant. Every failure becomes a {@link FineractException}
 * whose message names Fineract's reason and none of the server's addresses, since the model, and through it the
 * visitor, reads it.
 */
@Component
public class FineractClient {

	private final RestClient rest;

	private final JsonMapper json;

	public FineractClient(RestClient.Builder builder, FineractProperties properties, JsonMapper json) {
		this.json = json;
		this.rest = builder.baseUrl(properties.url())
			.defaultHeaders(headers -> {
				headers.setBasicAuth(properties.username(), properties.password());
				headers.set("Fineract-Platform-TenantId", properties.tenant());
				headers.setContentType(MediaType.APPLICATION_JSON);
			})
			.defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
				throw new FineractException(response.getStatusCode(), reason(response.getBody().readAllBytes()));
			})
			.build();
	}

	public Client client(long clientId) {
		return call(() -> rest.get().uri("/clients/{id}", clientId).retrieve().body(Client.class));
	}

	public List<LoanAccount> loanAccounts(long clientId) {
		ClientAccounts accounts = call(
				() -> rest.get().uri("/clients/{id}/accounts", clientId).retrieve().body(ClientAccounts.class));
		return accounts.loanAccounts() == null ? List.of() : accounts.loanAccounts();
	}

	public Optional<Loan> loan(long loanId) {
		return unlessMissing(() -> rest.get()
			.uri("/loans/{id}?associations=repaymentSchedule", loanId)
			.retrieve()
			.body(Loan.class));
	}

	public Optional<Loan> loanByExternalId(String externalId) {
		return unlessMissing(
				() -> rest.get().uri("/loans/external-id/{id}", externalId).retrieve().body(Loan.class));
	}

	public List<LoanProduct> loanProducts() {
		return call(() -> rest.get()
			.uri("/loanproducts")
			.retrieve()
			.body(new ParameterizedTypeReference<List<LoanProduct>>() {
			}));
	}

	public ScheduleEstimate calculateSchedule(LoanApplication application) {
		return call(() -> rest.post()
			.uri("/loans?command=calculateLoanSchedule")
			.body(application)
			.retrieve()
			.body(ScheduleEstimate.class));
	}

	public long submitLoan(LoanApplication application) {
		return call(() -> rest.post().uri("/loans").body(application).retrieve().body(Created.class)).loanId();
	}

	private static <T> T call(Supplier<T> request) {
		try {
			return request.get();
		}
		catch (ResourceAccessException unreachable) {
			throw new FineractException(HttpStatus.SERVICE_UNAVAILABLE, "Fineract is not reachable right now.");
		}
		catch (RestClientException unreadable) {
			throw new FineractException(HttpStatus.BAD_GATEWAY, "Fineract answered in a form the portal cannot read.");
		}
	}

	private static <T> Optional<T> unlessMissing(Supplier<T> request) {
		try {
			return Optional.of(call(request));
		}
		catch (FineractException failure) {
			if (failure.status().value() == HttpStatus.NOT_FOUND.value()) {
				return Optional.empty();
			}
			throw failure;
		}
	}

	// Fineract explains a refusal in errors[].defaultUserMessage, such as "Loan with externalId is already
	// registered.", and in a general defaultUserMessage when there is no list.
	private String reason(byte[] body) {
		try {
			JsonNode answer = json.readTree(body);
			JsonNode first = answer.path("errors").path(0).path("defaultUserMessage");
			String message = first.isString() ? first.asString() : answer.path("defaultUserMessage").asString("");
			return message.isBlank() ? "Fineract refused the request." : message;
		}
		catch (RuntimeException notJson) {
			return "Fineract refused the request.";
		}
	}

}
