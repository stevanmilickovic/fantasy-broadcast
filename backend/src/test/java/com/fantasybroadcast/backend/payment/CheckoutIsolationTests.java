package com.fantasybroadcast.backend.payment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fantasybroadcast.backend.customer.CurrentUser;
import com.fantasybroadcast.backend.customer.LeagueRegistrationService;
import com.fantasybroadcast.backend.customer.UserRole;
import com.fantasybroadcast.backend.fpl.FplLeagueType;
import com.fantasybroadcast.backend.live.MockLiveStateService;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CheckoutIsolationTests {
	@Test
	void anotherOwnersSubscriptionDoesNotBlockCheckoutForTheSameSource() throws Exception {
		var fixture = new Fixture();
		fixture.db.repository.saveSubscription(1, new SubscriptionTests().subscription("active", "standard", Instant.now(), Instant.now().plusSeconds(3600)), BillingPlan.STANDARD);
		assertThat(fixture.checkout(fixture.second).transactionId()).isEqualTo("txn_2");
		assertThatThrownBy(() -> fixture.checkout(fixture.first)).hasMessageContaining("already has a subscription");
		assertThat(fixture.db.repository.forLeague(2)).isNull();
	}

	@Test
	void independentCheckoutsAndRecoveryUseOwnerScopedReservationsAndOperations() throws Exception {
		var fixture = new Fixture();
		when(fixture.paddle.post(eq("/transactions"), any())).thenAnswer(call -> {
			var body = (Map<?, ?>) call.getArgument(1);
			var transaction = fixture.db.json.valueToTree(Map.of("id", "txn_" + ((Map<?, ?>) body.get("custom_data")).get("user_id"), "status", "ready", "custom_data", body.get("custom_data")));
			if (transaction.path("custom_data").path("user_id").asLong() == 1) throw new PaddleClient.UncertainResult("Timeout after creating transaction");
			return transaction;
		});
		assertThatThrownBy(() -> fixture.checkout(fixture.first)).isInstanceOf(PaddleClient.UncertainResult.class);
		assertThat(fixture.checkout(fixture.second).transactionId()).isEqualTo("txn_2");
		var row = fixture.db.jdbc.queryForMap("select * from billing_checkout where source_key = '1:DRAFT:100'");
		var operationId = (String) row.get("operation_id");
		var custom = fixture.db.operations.checkoutData(operationId);
		var recovered = fixture.db.json.valueToTree(Map.of("id", "txn_1", "status", "completed", "custom_data", custom));
		var sync = new SubscriptionSyncService(fixture.db.repository, fixture.paddle, fixture.properties, fixture.service,
				fixture.leagues, mock(MockLiveStateService.class), fixture.db.operations);
		sync.recoverCheckout(recovered);
		sync.recoverCheckout(recovered);
		assertThat(fixture.db.operations.pending("checkout:1:DRAFT:100")).isFalse();
		assertThat(fixture.db.jdbc.queryForObject("select transaction_id from billing_checkout where source_key = '1:DRAFT:100'", String.class)).isEqualTo("txn_1");
		assertThat(fixture.db.jdbc.queryForObject("select transaction_id from billing_checkout where source_key = '2:DRAFT:100'", String.class)).isEqualTo("txn_2");
		assertThat(fixture.service.verifyPurchase(recovered)).isEqualTo(new PaddleCheckoutService.Purchase(1, 100, FplLeagueType.DRAFT));
	}

	@Test
	void validPurchaseMetadataCannotBeAttachedToAnotherOwnersSubscription() throws Exception {
		var fixture = new Fixture();
		fixture.checkout(fixture.first);
		var operationId = fixture.db.jdbc.queryForObject("select operation_id from billing_checkout where source_key = '1:DRAFT:100'", String.class);
		var data = (tools.jackson.databind.node.ObjectNode) new SubscriptionTests().subscription("active", "standard", Instant.now(), Instant.now().plusSeconds(3600));
		fixture.db.repository.saveSubscription(2, data, BillingPlan.STANDARD);
		data.set("custom_data", fixture.db.operations.checkoutData(operationId));
		var sync = new SubscriptionSyncService(fixture.db.repository, fixture.paddle, fixture.properties, fixture.service,
				fixture.leagues, mock(MockLiveStateService.class), fixture.db.operations);
		assertThatThrownBy(() -> sync.acceptSubscription(data)).hasMessageContaining("do not match this league registration");
		assertThat(fixture.db.repository.forLeague(1)).isNull();
		assertThat(fixture.db.repository.forLeague(2).ownerId()).isEqualTo(2);
	}

	@Test
	void concurrentCheckoutRequestsForOneOwnerCannotCreateTwoProviderTransactions() throws Exception {
		var fixture = new Fixture();
		var started = new java.util.concurrent.CountDownLatch(1);
		var release = new java.util.concurrent.CountDownLatch(1);
		when(fixture.paddle.post(eq("/transactions"), any())).thenAnswer(call -> {
			started.countDown();
			if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Test did not release checkout");
			return fixture.db.json.createObjectNode().put("id", "txn_1");
		});
		try (var worker = java.util.concurrent.Executors.newSingleThreadExecutor()) {
			var pending = worker.submit(() -> fixture.checkout(fixture.first));
			try {
				assertThat(started.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
				assertThatThrownBy(() -> fixture.checkout(fixture.first)).hasMessageContaining("awaiting confirmation");
			} finally { release.countDown(); }
			assertThat(pending.get(5, java.util.concurrent.TimeUnit.SECONDS).transactionId()).isEqualTo("txn_1");
		}
		verify(fixture.paddle, times(1)).post(eq("/transactions"), any());
	}

	private static class Fixture {
		final BillingTestDatabase db = new BillingTestDatabase();
		final PaddleProperties properties = SubscriptionTests.properties();
		final LeagueRegistrationService leagues = mock(LeagueRegistrationService.class);
		final PaddleClient paddle = mock(PaddleClient.class);
		final CurrentUser first = new CurrentUser(1, "first@example.com", "First", UserRole.USER);
		final CurrentUser second = new CurrentUser(2, "second@example.com", "Second", UserRole.USER);
		final PaddleCheckoutService service = new PaddleCheckoutService(properties, leagues, db.repository, paddle, db.operations);

		Fixture() throws Exception {
			db.jdbc.update("insert into app_user values (2, 'second@example.com', 'Second')");
			db.jdbc.update("insert into league (id, fpl_league_id, display_name, owner_user_id) values (2, 100, 'Same source', 2)");
			properties.setApiKey("pdl_sdbx_apikey_test"); properties.setClientSideToken("test_token"); properties.setWebhookSecretKey("sandbox-secret");
			when(leagues.preview(100, FplLeagueType.DRAFT)).thenReturn(new LeagueRegistrationService.LeaguePreview("Same source", 2, null));
			when(paddle.post(eq("/transactions"), any())).thenAnswer(call -> {
				var body = (Map<?, ?>) call.getArgument(1);
				return db.json.valueToTree(Map.of("id", "txn_" + ((Map<?, ?>) body.get("custom_data")).get("user_id"), "status", "ready", "custom_data", body.get("custom_data")));
			});
		}

		PaddleCheckoutService.Checkout checkout(CurrentUser user) {
			return service.createCheckout(user, 100, FplLeagueType.DRAFT, "STANDARD", true, PaddleCheckoutService.TERMS_VERSION);
		}
	}
}
