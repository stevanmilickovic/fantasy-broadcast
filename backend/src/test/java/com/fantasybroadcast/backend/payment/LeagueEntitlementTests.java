package com.fantasybroadcast.backend.payment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fantasybroadcast.backend.customer.CurrentUser;
import com.fantasybroadcast.backend.customer.LeagueRegistrationService;
import com.fantasybroadcast.backend.customer.UserRole;
import com.fantasybroadcast.backend.fpl.FplLeagueScoring;
import com.fantasybroadcast.backend.fpl.FplLeagueType;
import com.fantasybroadcast.backend.live.MockLiveStateService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class LeagueEntitlementTests {
	private final SubscriptionTests fixtures = new SubscriptionTests();
	private final Instant now = Instant.now();

	@Test
	void premiumAndNarrationRespectPaidThroughCancellationGraceAndRefunds() {
		assertCapabilities(null, false, false);
		assertCapabilities(subscription(BillingPlan.STANDARD, "active", now.plusSeconds(60), null, false), true, false);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "active", now.plusSeconds(60), null, false), true, true);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "active", now.plusSeconds(60), now.plusSeconds(1), false), true, true);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "active", now.plusSeconds(60), now, false), false, false);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "active", now, null, false), false, false);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "past_due", now.minus(Duration.ofDays(2)), null, false), true, true);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "past_due", now.minus(Duration.ofDays(3)), null, false), false, false);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "canceled", now.plusSeconds(60), null, false), false, false);
		assertCapabilities(subscription(BillingPlan.AI_BROADCASTER, "active", now.plusSeconds(60), null, true), false, false);
	}

	@Test
	void synchronizationNeverChangesOperationalAvailabilityAcrossPaymentTransitions() throws Exception {
		var db = new BillingTestDatabase();
		var broadcasts = mock(MockLiveStateService.class);
		var sync = new SubscriptionSyncService(db.repository, mock(PaddleClient.class), SubscriptionTests.properties(),
				mock(PaddleCheckoutService.class), mock(LeagueRegistrationService.class), broadcasts, db.operations);
		for (var status : List.of("active", "past_due", "canceled")) {
			for (var enabled : List.of(true, false)) {
				db.jdbc.update("update league set service_enabled = ? where id = 1", enabled);
				db.repository.saveSubscription(1, fixtures.subscription(status, "ai", Instant.now(), now.plus(Duration.ofDays(20))), BillingPlan.AI_BROADCASTER);
				sync.applyAccess(db.repository.find("sub_test"));
				assertThat(db.jdbc.queryForObject("select service_enabled from league where id = 1", Boolean.class)).isEqualTo(enabled);
			}
		}
		db.repository.endRefundedAccess("sub_test");
		sync.applyAccess(db.repository.find("sub_test"));
		assertThat(db.jdbc.queryForObject("select ai_narration_enabled from league where id = 1", Boolean.class)).isFalse();
		verify(broadcasts, atLeastOnce()).updateLeagueNarration(1, false, false);
		verify(broadcasts, never()).updateLeagueEntitlement(anyLong(), anyBoolean(), anyBoolean());
	}

	@Test
	void lateEventsCannotRevokeTheLatestSubscriptionsNarration() throws Exception {
		var db = new BillingTestDatabase();
		db.repository.saveSubscription(1, fixtures.subscription("canceled", "standard", now, now.plusSeconds(60)), BillingPlan.STANDARD);
		var old = db.repository.find("sub_test");
		var replacement = (tools.jackson.databind.node.ObjectNode) fixtures.subscription("active", "ai", now, now.plusSeconds(60));
		replacement.put("id", "sub_new");
		db.repository.saveSubscription(1, replacement, BillingPlan.AI_BROADCASTER);
		var broadcasts = mock(MockLiveStateService.class);
		var sync = new SubscriptionSyncService(db.repository, mock(PaddleClient.class), SubscriptionTests.properties(),
				mock(PaddleCheckoutService.class), mock(LeagueRegistrationService.class), broadcasts, db.operations);
		sync.applyAccess(db.repository.find("sub_new"));
		sync.applyAccess(old);
		assertThat(db.jdbc.queryForObject("select ai_narration_enabled from league where id = 1", Boolean.class)).isTrue();
		verify(broadcasts, times(1)).updateLeagueNarration(1, true, true);
		var capabilities = new LeagueEntitlementService(db.repository).forLeagues(List.of(1L, 2L));
		assertThat(capabilities).containsOnlyKeys(1L);
		assertThat(capabilities.get(1L).premium()).isTrue();
	}

	@Test
	void leagueResponsesUseSubscriptionCapabilitiesForOwnersAndFollowers() throws Exception {
		var db = new BillingTestDatabase();
		db.jdbc.execute("alter table league add scoring_type varchar(20) default 'H2H'");
		db.jdbc.execute("alter table league add private_league boolean default true");
		db.jdbc.execute("alter table league add created_at timestamp default current_timestamp");
		db.jdbc.execute("create table league_registration (user_id bigint, league_id bigint)");
		db.jdbc.update("insert into app_user values (2, 'follower@example.com', 'Follower')");
		db.jdbc.update("insert into league_registration values (2, 1)");
		var leagues = new LeagueRegistrationService(db.jdbc, mock(com.fantasybroadcast.backend.fpl.FplDraftClient.class),
				new com.fantasybroadcast.backend.security.BroadcastSecurityProperties(), new LeagueEntitlementService(db.repository));
		var follower = new CurrentUser(2, "follower@example.com", "Follower", UserRole.USER);
		db.repository.saveSubscription(1, fixtures.subscription("active", "ai", now, now.plusSeconds(60)), BillingPlan.AI_BROADCASTER);
		assertThat(leagues.forUser(follower).getFirst().entitlements()).isEqualTo(new LeagueEntitlementService.Capabilities(true, true, true));
		assertThat(leagues.accessibleLeague(follower, 1).aiNarrationEnabled()).isTrue();
		db.repository.endRefundedAccess("sub_test");
		var free = leagues.accessibleLeague(follower, 1);
		assertThat(free.serviceEnabled()).isTrue();
		assertThat(free.entitlements()).isEqualTo(new LeagueEntitlementService.Capabilities(false, false, false));
		assertThat(free.aiNarrationEnabled()).isFalse();
		assertThat(leagues.forUser(new CurrentUser(3, "other@example.com", "Other", UserRole.USER))).isEmpty();
	}

	@Test
	void freeBroadcastAccessStillRequiresMembershipAndOperationalAvailability() {
		var leagues = mock(LeagueRegistrationService.class);
		var repository = mock(BillingRepository.class);
		var service = new SubscriptionService(repository, mock(PaddleClient.class), SubscriptionTests.properties(),
				mock(SubscriptionSyncService.class), leagues, mock(BillingOperations.class));
		var user = new CurrentUser(1, "owner@example.com", "Owner", UserRole.USER);
		when(leagues.accessibleLeague(user, 1)).thenReturn(league(true));
		assertThatCode(() -> service.requireBroadcastAccess(user, 1)).doesNotThrowAnyException();
		verifyNoInteractions(repository);
		when(leagues.accessibleLeague(user, 1)).thenReturn(league(false));
		assertThatThrownBy(() -> service.requireBroadcastAccess(user, 1)).isInstanceOfSatisfying(ResponseStatusException.class,
				error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
		when(leagues.accessibleLeague(user, 1)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
		assertThatThrownBy(() -> service.requireBroadcastAccess(user, 1)).isInstanceOf(ResponseStatusException.class);
	}

	@Test
	void migrationReenablesLegacyPaymentDisabledLeaguesOnlyOnce() throws Exception {
		var source = new org.h2.jdbcx.JdbcDataSource();
		source.setURL("jdbc:h2:mem:migration-" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
		var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
		jdbc.execute("create table league (id bigint primary key, service_enabled boolean)");
		jdbc.update("insert into league values (1, false), (2, true)");
		try (var connection = source.getConnection(); var migration = new liquibase.Liquibase(
				"db/changelog/changes/020-free-league-availability.yaml", new liquibase.resource.ClassLoaderResourceAccessor(),
				new liquibase.database.jvm.JdbcConnection(connection))) {
			migration.update(new liquibase.Contexts(), new liquibase.LabelExpression());
			assertThat(jdbc.queryForList("select service_enabled from league", Boolean.class)).containsExactly(true, true);
			jdbc.update("update league set service_enabled = false where id = 1");
			migration.update(new liquibase.Contexts(), new liquibase.LabelExpression());
			assertThat(jdbc.queryForObject("select service_enabled from league where id = 1", Boolean.class)).isFalse();
		}
	}

	private LeagueRegistrationService.RegisteredLeague league(boolean enabled) {
		return new LeagueRegistrationService.RegisteredLeague(1, 100, "League", FplLeagueType.DRAFT, FplLeagueScoring.H2H,
				enabled, false, false, 1, true);
	}

	private BillingRepository.Subscription subscription(BillingPlan plan, String status, Instant end, Instant cancelAt, boolean refunded) {
		return new BillingRepository.Subscription(1, 1, "sub_test", "ctm_test", plan, status, end, null, cancelAt, null, now, refunded);
	}

	private void assertCapabilities(BillingRepository.Subscription subscription, boolean premium, boolean narration) {
		assertThat(LeagueEntitlementService.capabilities(subscription, now))
				.isEqualTo(new LeagueEntitlementService.Capabilities(premium, narration, narration));
	}
}
