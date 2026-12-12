package com.fantasybroadcast.backend.customer;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fantasybroadcast.backend.fpl.*;
import com.fantasybroadcast.backend.live.LiveStandingView;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class LeagueDeductionTests extends LeaguePrivacyTests {
	private LeagueDeductionService deductions;
	private final Set<Long> premium = new HashSet<>();
	private final String id = "00000000-0000-4000-8000-000000000001";
	private final JsonMapper json = JsonMapper.builder().build();

	@BeforeEach void deductionSetup() throws Exception {
		premium.addAll(List.of(1L, 2L));
		when(entitlements.forLeagues(anyList())).thenAnswer(call -> {
			List<Long> ids = call.getArgument(0);
			var result = new HashMap<Long, com.fantasybroadcast.backend.payment.LeagueEntitlementService.Capabilities>();
			for (var leagueId : ids) result.put(leagueId, new com.fantasybroadcast.backend.payment.LeagueEntitlementService.Capabilities(premium.contains(leagueId), false, false));
			return result;
		});
		try (var connection = jdbc.getDataSource().getConnection(); var migration = new liquibase.Liquibase("db/changelog/changes/022-league-point-deductions.yaml", new liquibase.resource.ClassLoaderResourceAccessor(), new liquibase.database.jvm.JdbcConnection(connection))) {
			migration.update(new liquibase.Contexts(), new liquibase.LabelExpression());
		}
		when(fpl.getCurrentFantasyBootstrapStatic()).thenReturn(json.readTree("""
				{"events":[{"id":1,"deadline_time":"2026-08-14T17:30:00Z"}]}
				"""));
		when(fpl.getLeagueDetails(100)).thenReturn(json.readTree("""
				{"league_entries":[{"id":42,"entry_id":9001,"entry_name":"First club"}],"standings":[{"league_entry":42,"rank":1,"total":12,"points_for":500}]}
				"""));
		when(fpl.getClassicPointsLeagueStandings(200)).thenReturn(json.readTree("""
				{"standings":{"results":[{"entry":8001,"entry_name":"Classic club","rank":1,"total":100}]}}
				"""));
		deductions = new LeagueDeductionService(jdbc, leagues, memberships, fpl, new FplDraftMapper());
	}

	@Test void managerOnlyPremiumWritesValidateTargetsAmountsAndNotes() {
		assertThatThrownBy(() -> deductions.save(follower, 1, "2026-2027", id, null, 9001, 3, "Rule breach")).isInstanceOf(ResponseStatusException.class);
		assertThatThrownBy(() -> deductions.settings(follower, 1)).isInstanceOf(ResponseStatusException.class);
		assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", id, null, 8001, 3, "Wrong registration")).hasMessageContaining("Choose a club");
		for (var amount : List.of(-1, 0, 100001)) assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", id, null, 9001, amount, "Rule breach")).isInstanceOf(ResponseStatusException.class);
		assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", id, null, 9001, 3, " ")).isInstanceOf(ResponseStatusException.class);
		assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", "bad", null, 9001, 3, "Reason")).isInstanceOf(ResponseStatusException.class);
		assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", id, null, 9001, 3, "x".repeat(1001))).isInstanceOf(ResponseStatusException.class);
		premium.clear();
		assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", id, null, 9001, 3, "Rule breach")).hasMessageContaining("requires Premium");
		var admin = new CurrentUser(1, "owner@example.com", "Admin", UserRole.ADMIN);
		assertThatThrownBy(() -> deductions.save(admin, 1, "2026-2027", id, null, 9001, 3, "Rule breach")).hasMessageContaining("requires Premium");
		assertThat(jdbc.queryForObject("select count(*) from league_point_deduction_revision", Integer.class)).isZero();
	}

	@Test void retriesEditsAndRemovalPreserveAttributionAndRejectStaleWrites() {
		deductions.save(owner, 1, "2026-2027", id, null, 9001, 3, "  Late lineup  ");
		deductions.save(owner, 1, "2026-2027", id, null, 9001, 3, "Late lineup");
		assertThat(deductions.settings(owner, 1).history()).hasSize(1);
		deductions.save(owner, 1, "2026-2027", id, 1, 9001, 6, "Second violation");
		assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", id, 1, 9001, 4, "Stale edit")).hasMessageContaining("changed");
		assertThatThrownBy(() -> deductions.remove(owner, 1, "2026-2027", id, 1)).hasMessageContaining("changed");
		deductions.remove(owner, 1, "2026-2027", id, 2);
		deductions.remove(owner, 1, "2026-2027", id, 2);
		var history = deductions.settings(owner, 1).history();
		assertThat(history).hasSize(3);
		assertThat(history.getFirst().removed()).isTrue();
		assertThat(history).allMatch(row -> row.actorUserId() == owner.id() && !row.createdAt().isBlank());
		assertThat(history.getLast().note()).isEqualTo("Late lineup");
		assertThat(deductions.adjust(1, FplLeagueType.DRAFT, FplLeagueScoring.H2H, rows()).getFirst().total()).isEqualTo(12);
	}

	@Test void appliedDeductionsSurviveExpiryAndStayIsolatedAcrossRegistrationsAndSeasons() {
		deductions.save(owner, 1, "2026-2027", id, null, 9001, 15, "Penalty");
		premium.clear();
		var row = deductions.adjust(1, FplLeagueType.DRAFT, FplLeagueScoring.H2H, rows()).getFirst();
		assertThat(row.total()).isEqualTo(-3);
		assertThat(row.originalTotal()).isEqualTo(12);
		assertThat(row.gameweekPoints()).isEqualTo(40);
		assertThat(row.pointsFor()).isEqualTo(500);
		assertThat(row.deductions()).containsExactly(new LiveStandingView.Deduction(id, 15, "Penalty"));
		assertThat(deductions.settings(owner, 1).premium()).isFalse();
		assertThatThrownBy(() -> deductions.remove(owner, 1, "2026-2027", id, 1)).hasMessageContaining("requires Premium");
		assertThat(deductions.adjust(2, FplLeagueType.DRAFT, FplLeagueScoring.H2H, rows())).isEqualTo(rows());
		when(fpl.getCurrentFantasyBootstrapStatic()).thenReturn(json.readTree("""
				{"events":[{"id":1,"deadline_time":"2027-08-14T17:30:00Z"}]}
				"""));
		assertThat(deductions.adjust(1, FplLeagueType.DRAFT, FplLeagueScoring.H2H, rows())).isEqualTo(rows());
		assertThat(deductions.settings(owner, 1).history()).isEmpty();
		premium.add(1L);
		assertThatThrownBy(() -> deductions.save(owner, 1, "2026-2027", id, null, 9001, 3, "Stale season")).hasMessageContaining("season changed");
		assertThat(jdbc.queryForObject("select count(*) from league_point_deduction_revision", Integer.class)).isEqualTo(1);
	}

	@Test void reranksChampionshipPointsUsingExistingH2hAndTransferTieBreaks() {
		var rows = List.of(new LiveStandingView("42", "A", "First", 1, 12, 40, 500), new LiveStandingView("43", "B", "Second", 2, 10, 30, 600));
		var changes = List.of(new LeagueDeductionService.Revision(id, 1, 9001, "42", "First", 2, "Reason", false, 1L, "now"));
		var h2h = LeagueDeductionService.apply(rows, changes, true, Map.of());
		assertThat(h2h).extracting(LiveStandingView::teamId).containsExactly("43", "42");
		assertThat(h2h).extracting(LiveStandingView::position).containsExactly(1, 2);
		var points = LeagueDeductionService.apply(rows, changes, false, Map.of("42", 3, "43", 4));
		assertThat(points).extracting(LiveStandingView::teamId).containsExactly("42", "43");
		var tied = LeagueDeductionService.apply(rows, changes, false, Map.of("42", 3, "43", 3));
		assertThat(tied).extracting(LiveStandingView::position).containsExactly(1, 1);
		assertThat(LeagueDeductionService.apply(h2h, changes, true, Map.of())).isEqualTo(h2h);
	}

	@Test void officialDraftStandingsUseTheSeparateManagerIdentityAndLocalTotals() {
		deductions.save(owner, 1, "2026-2027", id, null, 9001, 3, "Reason");
		var row = deductions.official(leagues.accessibleLeague(owner, 1), fpl.getLeagueDetails(100)).getFirst();
		assertThat(row.teamId()).isEqualTo("42");
		assertThat(row.total()).isEqualTo(9);
		assertThat(row.pointsFor()).isEqualTo(500);
		assertThat(fpl.getLeagueDetails(100).path("standings").get(0).path("total").asInt()).isEqualTo(12);
	}

	@Test void classicDeductionUsesFantasyTotalsAndExcludesChipTransfersFromTies() {
		when(fpl.getClassicPointsLeagueStandings(200)).thenReturn(json.readTree("""
				{"standings":{"results":[{"entry":8001,"entry_name":"Classic club","rank":1,"total":100},
				{"entry":8002,"entry_name":"Other club","rank":2,"total":97}]}}
				"""));
		deductions.save(follower, 2, "2026-2027", id, null, 8001, 3, "Reason");
		when(fpl.getEntryHistory(FplLeagueType.CLASSIC, 8001)).thenReturn(json.readTree("""
				{"current":[{"event":1,"event_transfers":2},{"event":2,"event_transfers":15}],"chips":[{"event":2,"name":"wildcard"}]}
				"""));
		when(fpl.getEntryHistory(FplLeagueType.CLASSIC, 8002)).thenReturn(json.readTree("""
				{"current":[{"event":1,"event_transfers":4}],"chips":[]}
				"""));
		var rows = deductions.official(leagues.accessibleLeague(follower, 2), fpl.getClassicPointsLeagueStandings(200));
		assertThat(rows).extracting(LiveStandingView::teamId).containsExactly("8001", "8002");
		assertThat(rows).extracting(LiveStandingView::position).containsExactly(1, 2);
		assertThat(rows.getFirst().total()).isEqualTo(97);
		assertThat(rows.getFirst().originalTotal()).isEqualTo(100);
	}

	private List<LiveStandingView> rows() { return List.of(new LiveStandingView("42", "Manager", "Club", 1, 12, 40, 500)); }
}
