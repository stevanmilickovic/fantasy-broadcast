package com.fantasybroadcast.backend.customer;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.fantasybroadcast.backend.fpl.FplLeagueType;
import com.fantasybroadcast.backend.fpl.FplDraftClient;
import com.fantasybroadcast.backend.security.BroadcastSecurityProperties;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class LeaguePrivacyTests {
	JdbcTemplate jdbc;
	FplDraftClient fpl;
	LeagueRegistrationService leagues;
	com.fantasybroadcast.backend.payment.LeagueEntitlementService entitlements;
	LeagueMembershipService memberships;
	final CurrentUser owner = new CurrentUser(1, "owner@example.com", "Owner", UserRole.USER);
	final CurrentUser follower = new CurrentUser(2, "follower@example.com", "Follower", UserRole.USER);
	@Test void administrativeLeagueListsUseNamesAndIdsWithoutEmailDisclosure() throws Exception {
		leagues.follow(follower, 1);
		var admin = new CurrentUser(3, "admin@example.test", "Admin", UserRole.ADMIN);
		var page = leagues.allForAdmin(admin, 0, 10, "");
		var json = new tools.jackson.databind.ObjectMapper().writeValueAsString(page);
		assertThat(json).contains("Owner (#1)", "Follower (#2)")
				.doesNotContain("ownerEmail", owner.email(), follower.email());
		assertThatThrownBy(() -> leagues.allForAdmin(follower, 0, 10, ""))
				.isInstanceOf(ResponseStatusException.class);
	}
	@BeforeEach void setup() throws Exception {
		var source = new JdbcDataSource();
		source.setURL("jdbc:h2:mem:" + java.util.UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
		jdbc = new JdbcTemplate(source);
		jdbc.execute("create table app_user (id bigint primary key, email varchar(320), display_name varchar(160), role varchar(20) default 'USER')");
		jdbc.execute("create table league (id bigint auto_increment primary key, owner_user_id bigint, fpl_league_id bigint, display_name varchar(160), league_type varchar(20), scoring_type varchar(20), service_enabled boolean default true, ai_narration_enabled boolean default false, voice_narration_enabled boolean default false, created_at timestamp default current_timestamp, updated_at timestamp default current_timestamp)");
		jdbc.execute("create unique index uq_league_owner_source on league (owner_user_id, fpl_league_id, league_type)");
		jdbc.execute("create table league_registration (user_id bigint, league_id bigint, created_at timestamp default current_timestamp, primary key(user_id,league_id))");
		try (var connection = source.getConnection(); var migration = new liquibase.Liquibase("db/changelog/changes/015-league-privacy.yaml", new liquibase.resource.ClassLoaderResourceAccessor(), new liquibase.database.jvm.JdbcConnection(connection))) {
			migration.update(new liquibase.Contexts(), new liquibase.LabelExpression());
		}
		jdbc.update("insert into app_user (id, email, display_name) values (1,'owner@example.com','Owner'),(2,'follower@example.com','Follower')");
		jdbc.update("insert into league (id, owner_user_id, fpl_league_id, display_name, league_type, scoring_type, service_enabled) values (1,1,100,'League','DRAFT','H2H',true),(2,2,200,'Other','CLASSIC','TOTAL_POINTS',true)");
		fpl = mock(FplDraftClient.class);
		entitlements = mock(com.fantasybroadcast.backend.payment.LeagueEntitlementService.class);
		leagues = new LeagueRegistrationService(jdbc, fpl, new BroadcastSecurityProperties(), entitlements);
		memberships = new LeagueMembershipService(jdbc);
	}

	@Test void newRegistrationsStartPrivateAndExistingLeaguesKeepTheirPrivacy() {
		var source = new tools.jackson.databind.ObjectMapper().readTree("""
				{"league":{"name":"New League","scoring":"h"},"league_entries":[{},{}]}
				""");
		when(fpl.getLeagueDetails(300)).thenReturn(source);
		when(fpl.getLeagueDetails(400)).thenReturn(source);
		var admin = new CurrentUser(3, "admin@example.com", "Admin", UserRole.ADMIN);
		jdbc.update("insert into app_user (id, email, display_name, role) values (3, 'admin@example.com', 'Admin', 'ADMIN')");
		var adminLeague = leagues.register(admin, 300, FplLeagueType.DRAFT);
		assertThat(adminLeague.privateLeague()).isTrue();
		assertThat(leagues.follow(follower, adminLeague.id()).status()).isEqualTo("PENDING");
		var purchasedLeague = leagues.registerPurchase(owner.id(), 400, FplLeagueType.DRAFT);
		assertThat(purchasedLeague.privateLeague()).isTrue();
		assertThat(leagues.registerPurchase(owner.id(), 100, FplLeagueType.DRAFT).privateLeague()).isFalse();
	}

	@Test void leagueManagersCanPageAndRemoveApprovedFollowers() {
		var secondFollower = new CurrentUser(3, "second@example.com", "Second follower", UserRole.USER);
		var admin = new CurrentUser(4, "admin@example.com", "Admin", UserRole.ADMIN);
		jdbc.update("insert into app_user (id, email, display_name) values (?, ?, ?)",
				secondFollower.id(), secondFollower.email(), secondFollower.displayName());
		leagues.follow(owner, 1);
		leagues.follow(follower, 1);
		memberships.setPrivacy(owner, 1, true);
		assertThat(leagues.follow(secondFollower, 1).status()).isEqualTo("PENDING");
		assertThat(memberships.followers(owner, 1, 0, 1).totalItems()).isEqualTo(1);
		memberships.decide(admin, 1, secondFollower.id(), true);
		jdbc.update("update league_registration set created_at = '2026-01-01 00:00:00'");
		var first = memberships.followers(owner, 1, 0, 1);
		assertThat(first.totalItems()).isEqualTo(2);
		assertThat(first.items()).containsExactly(new LeagueMembershipService.Follower(follower.id(), follower.displayName()));
		var second = memberships.followers(admin, 1, 1, 1);
		assertThat(second.items()).containsExactly(new LeagueMembershipService.Follower(secondFollower.id(), secondFollower.displayName()));
		assertThatThrownBy(() -> memberships.followers(follower, 1, 0, 1))
				.isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
		assertThatThrownBy(() -> memberships.removeFollower(follower, 1, secondFollower.id()))
				.isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
		assertThatThrownBy(() -> memberships.removeFollower(admin, 1, owner.id()))
				.isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
		memberships.removeFollower(admin, 1, secondFollower.id());
		assertThat(memberships.followers(owner, 1, second.page(), second.size())).isEqualTo(
				new LeagueMembershipService.FollowerPage(first.items(), 0, 1, 1));
		assertThatThrownBy(() -> leagues.accessibleLeague(secondFollower, 1))
				.isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
		assertThat(leagues.follow(secondFollower, 1).status()).isEqualTo("PENDING");
		memberships.setPrivacy(owner, 1, false);
		memberships.removeFollower(owner, 1, secondFollower.id());
		assertThat(leagues.follow(secondFollower, 1).status()).isEqualTo("APPROVED");
	}
	@Test void registeredDirectoryPagesNewestFirstAndFiltersOnlyEnabledLeagues() {
		jdbc.update("update league set created_at = '2026-01-01 00:00:00'");
		var first = leagues.searchRegistered("", 0, 1);
		assertThat(first.totalItems()).isEqualTo(2);
		assertThat(first.items()).extracting(LeagueRegistrationService.RegisteredLeague::id).containsExactly(2L);
		assertThat(leagues.searchRegistered("", 1, 1).items()).extracting(LeagueRegistrationService.RegisteredLeague::id).containsExactly(1L);
		assertThat(leagues.searchRegistered("", 2, 1).items()).isEmpty();
		assertThat(leagues.searchRegistered(" LEAGUE ", 0, 10).totalItems()).isEqualTo(1);
		assertThat(leagues.searchRegistered("200", 0, 10).items()).extracting(LeagueRegistrationService.RegisteredLeague::id).containsExactly(2L);
		jdbc.update("update league set created_at = '2026-02-01 00:00:00' where id = 1");
		assertThat(leagues.searchRegistered("", 0, 10).items()).extracting(LeagueRegistrationService.RegisteredLeague::id).containsExactly(1L, 2L);
		jdbc.update("update league set service_enabled = false where id = 2");
		assertThat(leagues.searchRegistered("", 0, 10).totalItems()).isEqualTo(1);
	}

	@Test void privateRequestsCannotReadLeagueUntilOwnerApproves() {
		memberships.setPrivacy(owner, 1, true);
		assertThat(leagues.follow(follower, 1).status()).isEqualTo("PENDING");
		leagues.follow(follower, 1);
		assertThat(memberships.requests(owner, 1L)).hasSize(1);
		assertThatThrownBy(() -> leagues.accessibleLeague(follower, 1)).isInstanceOf(ResponseStatusException.class);
		assertThat(leagues.forUser(follower)).extracting(LeagueRegistrationService.RegisteredLeague::id).doesNotContain(1L);
		assertThatThrownBy(() -> memberships.decide(follower, 1, 2, true)).isInstanceOf(ResponseStatusException.class);
		memberships.decide(owner, 1, 2, true);
		assertThat(leagues.accessibleLeague(follower, 1).id()).isEqualTo(1);
		assertThat(memberships.requests(follower, null)).isEmpty();
		assertThatThrownBy(() -> memberships.decide(owner, 1, 2, false)).isInstanceOf(ResponseStatusException.class);
	}
	@Test void rejectionCancellationAndPublicTransitionPreserveMembershipRules() {
		assertThat(leagues.follow(follower, 1).status()).isEqualTo("APPROVED");
		memberships.setPrivacy(owner, 1, true);
		assertThat(leagues.accessibleLeague(follower, 1)).isNotNull();
		leagues.unfollow(follower, 1);
		leagues.follow(follower, 1);
		memberships.decide(owner, 1, 2, false);
		assertThat(memberships.requests(follower, null).getFirst().status()).isEqualTo("REJECTED");
		leagues.follow(follower, 1);
		memberships.cancel(follower, 1);
		assertThat(memberships.requests(follower, null)).isEmpty();
		leagues.follow(follower, 1);
		memberships.setPrivacy(owner, 1, false);
		assertThat(leagues.accessibleLeague(follower, 1)).isNotNull();
		assertThat(memberships.requests(follower, null)).isEmpty();
		assertThatThrownBy(() -> memberships.setPrivacy(owner, 2, true)).isInstanceOf(ResponseStatusException.class);
		assertThat(leagues.accessibleLeague(owner, 1)).isNotNull();
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.EnumSource(FplLeagueType.class)
	void differentOwnersCanRegisterTheSameSourceWithoutSharingMembership(FplLeagueType type) throws Exception {
		var json = new tools.jackson.databind.ObjectMapper();
		var source = json.readTree("{\"league\":{\"name\":\"Shared source\",\"scoring\":\"h\"},\"league_entries\":[{},{}],\"standings\":{\"results\":[{},{}]}}");
		when(fpl.getLeagueDetails(300)).thenReturn(source);
		when(fpl.getClassicLeagueStandings(300)).thenReturn(source);
		var first = leagues.registerPurchase(owner.id(), 300, type);
		var second = leagues.registerPurchase(follower.id(), 300, type);
		assertThat(first.id()).isNotEqualTo(second.id());
		assertThat(first.privateLeague()).isTrue();
		assertThat(second.privateLeague()).isTrue();
		assertThat(leagues.registerPurchase(owner.id(), 300, type).id()).isEqualTo(first.id());
		assertThat(leagues.forUser(owner)).extracting(LeagueRegistrationService.RegisteredLeague::id).doesNotContain(second.id());
		assertThatThrownBy(() -> leagues.accessibleLeague(owner, second.id())).isInstanceOf(ResponseStatusException.class);
		assertThatThrownBy(() -> memberships.setPrivacy(owner, second.id(), false)).isInstanceOf(ResponseStatusException.class);
		assertThat(leagues.follow(owner, second.id()).status()).isEqualTo("PENDING");
		assertThat(leagues.searchRegistered("Shared source", 0, 10).items())
				.extracting(LeagueRegistrationService.RegisteredLeague::id).containsExactlyInAnyOrder(first.id(), second.id());
		assertThat(jdbc.queryForObject("select count(*) from league_registration where league_id = ? and user_id = ?", Integer.class, second.id(), owner.id())).isZero();
	}

	@Test void freeRegistrationNeedsNoPaymentAndPreservesOwnedRegistrationAndPrivacy() throws Exception {
		var source = new tools.jackson.databind.ObjectMapper().readTree("{\"league\":{\"name\":\"Free league\",\"scoring\":\"h\"},\"league_entries\":[{},{}]}");
		when(fpl.getLeagueDetails(300)).thenReturn(source);
		var first = leagues.register(owner, 300, FplLeagueType.DRAFT);
		assertThat(first.privateLeague()).isTrue();
		assertThat(first.serviceEnabled()).isTrue();
		assertThat(first.entitlements().premium()).isFalse();
		assertThat(leagues.register(owner, 300, FplLeagueType.DRAFT).id()).isEqualTo(first.id());
		assertThat(leagues.hasOtherRegistration(owner.id(), 300, FplLeagueType.DRAFT)).isFalse();
		assertThat(leagues.hasOtherRegistration(follower.id(), 300, FplLeagueType.DRAFT)).isTrue();
		var second = leagues.register(follower, 300, FplLeagueType.DRAFT);
		assertThat(second.id()).isNotEqualTo(first.id());
		assertThat(leagues.hasOtherRegistration(owner.id(), 300, FplLeagueType.DRAFT)).isTrue();
		assertThat(leagues.registerPurchase(owner.id(), 300, FplLeagueType.DRAFT).id()).isEqualTo(first.id());
	}

	@Test void unavailablePremiumCheckoutLeavesAUsableFreeRegistration() throws Exception {
		when(fpl.getLeagueDetails(300)).thenReturn(new tools.jackson.databind.ObjectMapper().readTree("{\"league\":{\"name\":\"Free fallback\",\"scoring\":\"h\"},\"league_entries\":[{},{}]}"));
		var billing = org.mockito.Mockito.mock(com.fantasybroadcast.backend.payment.BillingRepository.class);
		var checkout = new com.fantasybroadcast.backend.payment.PaddleCheckoutService(
				new com.fantasybroadcast.backend.payment.PaddleProperties(), leagues, billing,
				org.mockito.Mockito.mock(com.fantasybroadcast.backend.payment.PaddleClient.class),
				org.mockito.Mockito.mock(com.fantasybroadcast.backend.payment.BillingOperations.class));
		assertThatThrownBy(() -> checkout.createCheckout(owner, 300, FplLeagueType.DRAFT, "STANDARD", true,
				com.fantasybroadcast.backend.payment.PaddleCheckoutService.TERMS_VERSION)).hasMessageContaining("checkout is not configured");
		var free = leagues.forUser(owner).stream().filter(league -> league.fplLeagueId() == 300).findFirst().orElseThrow();
		assertThat(free.privateLeague()).isTrue();
		assertThat(free.serviceEnabled()).isTrue();
		assertThat(free.entitlements().premium()).isFalse();
	}

	@Test void freeRegistrationPreservesManagerLimitsAndMockLeagueRejection() throws Exception {
		var json = new tools.jackson.databind.ObjectMapper();
		var oversized = json.createObjectNode();
		oversized.putObject("league").put("name", "Oversized").put("scoring", "h");
		var entries = oversized.putArray("league_entries");
		for (int i = 0; i < 51; i++) entries.addObject();
		when(fpl.getLeagueDetails(300)).thenReturn(oversized);
		assertThatThrownBy(() -> leagues.register(owner, 300, FplLeagueType.DRAFT)).hasMessageContaining("maximum is 50");
		when(fpl.getLeagueDetails(300)).thenReturn(json.readTree("{\"league\":{\"name\":\"Mock\",\"scoring\":\"m\"},\"league_entries\":[{},{}]}"));
		assertThatThrownBy(() -> leagues.register(owner, 300, FplLeagueType.DRAFT)).hasMessageContaining("Mock leagues cannot be registered");
		assertThat(jdbc.queryForObject("select count(*) from league where fpl_league_id=300", Integer.class)).isZero();
	}

	@Test void concurrentFreeRegistrationAndPurchaseConvergeOnOneOwnedRegistration() throws Exception {
		var source = new tools.jackson.databind.ObjectMapper().readTree("{\"league\":{\"name\":\"Concurrent\",\"scoring\":\"h\"},\"league_entries\":[{},{}]}");
		when(fpl.getLeagueDetails(300)).thenReturn(source);
		var transactions = new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.support.JdbcTransactionManager(jdbc.getDataSource()));
		try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
			var first = workers.submit(() -> transactions.execute(status -> leagues.register(owner, 300, FplLeagueType.DRAFT)));
			var second = workers.submit(() -> transactions.execute(status -> leagues.registerPurchase(owner.id(), 300, FplLeagueType.DRAFT)));
			assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS).id()).isEqualTo(second.get(10, java.util.concurrent.TimeUnit.SECONDS).id());
			assertThat(jdbc.queryForObject("select count(*) from league where owner_user_id = 1 and fpl_league_id = 300", Integer.class)).isEqualTo(1);
		}
	}

	@Test void simultaneousFollowsAndDecisionsCannotCreateDuplicateMemberships() throws Exception {
		memberships.setPrivacy(owner, 1, true);
		var transactions = new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.support.JdbcTransactionManager(jdbc.getDataSource()));
		try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
			var first = workers.submit(() -> transactions.execute(status -> leagues.follow(follower, 1)));
			var second = workers.submit(() -> transactions.execute(status -> leagues.follow(follower, 1)));
			assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS).status()).isEqualTo("PENDING");
			assertThat(second.get(10, java.util.concurrent.TimeUnit.SECONDS).status()).isEqualTo("PENDING");
			assertThat(memberships.requests(owner, 1L)).hasSize(1);
			var approve = workers.submit(() -> transactions.executeWithoutResult(status -> memberships.decide(owner, 1, 2, true)));
			var makePublic = workers.submit(() -> transactions.executeWithoutResult(status -> memberships.setPrivacy(owner, 1, false)));
			try { approve.get(10, java.util.concurrent.TimeUnit.SECONDS); }
			catch (java.util.concurrent.ExecutionException conflict) { assertThat(conflict.getCause()).isInstanceOf(ResponseStatusException.class); }
			makePublic.get(10, java.util.concurrent.TimeUnit.SECONDS);
			assertThat(jdbc.queryForObject("select count(*) from league_registration where league_id = 1 and user_id = 2", Integer.class)).isEqualTo(1);
		}
	}
}
