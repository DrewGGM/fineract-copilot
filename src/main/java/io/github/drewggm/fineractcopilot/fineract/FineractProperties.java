package io.github.drewggm.fineractcopilot.fineract;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

/**
 * @param url the Fineract API root, such as {@code http://fineract:8080/fineract-provider/api/v1}
 * @param tenant the tenant identifier sent as {@code Fineract-Platform-TenantId}
 * @param username the Fineract user the portal calls the API as
 * @param password that user's password
 */
@ConfigurationProperties("fineract")
public record FineractProperties(String url, String tenant, String username, String password) {

	public FineractProperties {
		Assert.hasText(url, "FINERACT_URL is required");
		Assert.hasText(tenant, "FINERACT_TENANT is required");
		Assert.hasText(username, "FINERACT_USERNAME is required");
		Assert.hasText(password, "FINERACT_PASSWORD is required");
	}

}
