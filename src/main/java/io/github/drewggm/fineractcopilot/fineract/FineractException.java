package io.github.drewggm.fineractcopilot.fineract;

import org.springframework.http.HttpStatusCode;

public class FineractException extends RuntimeException {

	private final HttpStatusCode status;

	public FineractException(HttpStatusCode status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatusCode status() {
		return status;
	}

}
