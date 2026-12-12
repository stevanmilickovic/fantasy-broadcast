package com.fantasybroadcast.backend.customer;

import com.fantasybroadcast.backend.fpl.*;
import com.fantasybroadcast.backend.live.LiveStandingView;
import com.fantasybroadcast.backend.live.LeagueLiveProjection;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
@Profile("db & !test")
public class LeagueDeductionService {
	private final JdbcTemplate jdbc;
	private final LeagueRegistrationService leagues;
	private final LeagueMembershipService memberships;
	private final FplDraftClient fpl;
	private final FplDraftMapper mapper;

	public LeagueDeductionService(JdbcTemplate jdbc, LeagueRegistrationService leagues,
			LeagueMembershipService memberships, FplDraftClient fpl, FplDraftMapper mapper) {
		this.jdbc = jdbc;
		this.leagues = leagues;
		this.memberships = memberships;
		this.fpl = fpl;
		this.mapper = mapper;
	}

	public Settings settings(CurrentUser user, long leagueId) {
		memberships.requireOwner(user, leagueId);
		var league = leagues.accessibleLeague(user, leagueId);
		var season = currentSeason();
		return new Settings(season, league.entitlements().premium(), teams(league), history(leagueId, season));
	}

	@Transactional
	public void save(CurrentUser user, long leagueId, String expectedSeason, String id, Integer expectedRevision, long entryId, int amount, String note) {
		validate(id, amount, note);
		var league = requireManagerPremium(user, leagueId);
		var season = requireSeason(expectedSeason);
		var history = history(leagueId, season);
		var previous = latest(history).stream().filter(row -> row.id().equals(id)).findFirst().orElse(null);
		if (expectedRevision == null && previous != null) {
			if (!previous.removed() && previous.entryId() == entryId && previous.amount() == amount && previous.note().equals(note.strip())) return;
			throw conflict();
		}
		if (expectedRevision != null && (previous == null || previous.removed() || previous.revision() != expectedRevision || previous.entryId() != entryId)) throw conflict();
		var team = teams(league).stream().filter(candidate -> candidate.entryId() == entryId).findFirst()
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a club in this league and season."));
		var current = latest(history);
		var total = current.stream().filter(row -> !row.removed() && row.entryId() == entryId && !row.id().equals(id)).mapToLong(Revision::amount).sum();
		if (total + amount > 1_000_000 || previous == null && current.size() >= 200)
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This league has reached its deduction limit.");
		append(leagueId, season, id, previous == null ? 1 : previous.revision() + 1, team, amount, note.strip(), false, user.id());
	}

	@Transactional
	public void remove(CurrentUser user, long leagueId, String expectedSeason, String id, int expectedRevision) {
		requireManagerPremium(user, leagueId);
		var season = requireSeason(expectedSeason);
		var previous = latest(history(leagueId, season)).stream().filter(row -> row.id().equals(id)).findFirst().orElseThrow(LeagueDeductionService::conflict);
		if (previous.removed() && previous.revision() == expectedRevision + 1) return;
		if (previous.removed() || previous.revision() != expectedRevision) throw conflict();
		append(leagueId, season, id, previous.revision() + 1,
				new Team(previous.entryId(), previous.managerId(), previous.teamName()), previous.amount(), previous.note(), true, user.id());
	}

	private LeagueRegistrationService.RegisteredLeague requireManagerPremium(CurrentUser user, long leagueId) {
		jdbc.queryForList("select id from league where id = ? for update", Long.class, leagueId);
		memberships.requireOwner(user, leagueId);
		var league = leagues.accessibleLeague(user, leagueId);
		if (!league.entitlements().premium()) throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "Managing points deductions requires Premium.");
		return league;
	}

	private void append(long leagueId, String season, String id, int revision, Team team, int amount, String note, boolean removed, long actor) {
		jdbc.update("""
				insert into league_point_deduction_revision
				(league_id, season, deduction_id, revision, entry_id, manager_id, team_name, amount, note, removed, actor_user_id)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""", leagueId, season, id, revision, team.entryId(), team.managerId(), team.name(), amount, note, removed, actor);
	}

	private List<Revision> history(long leagueId, String season) {
		return jdbc.query("""
				select * from league_point_deduction_revision where league_id = ? and season = ?
				order by created_at desc, revision desc, deduction_id
				""", (row, index) -> new Revision(row.getString("deduction_id"), row.getInt("revision"), row.getLong("entry_id"),
						row.getString("manager_id"), row.getString("team_name"), row.getInt("amount"), row.getString("note"),
						row.getBoolean("removed"), row.getObject("actor_user_id", Long.class), row.getTimestamp("created_at").toInstant().toString()), leagueId, season);
	}

	private static List<Revision> latest(List<Revision> history) {
		var rows = new LinkedHashMap<String, Revision>();
		for (var row : history) rows.merge(row.id(), row, (a, b) -> a.revision() > b.revision() ? a : b);
		return List.copyOf(rows.values());
	}

	private String requireSeason(String expectedSeason) {
		var season = currentSeason();
		if (!season.equals(expectedSeason)) throw new ResponseStatusException(HttpStatus.CONFLICT, "The season changed. Refresh before managing deductions.");
		return season;
	}

	public String currentSeason() {
		for (var event : fpl.getCurrentFantasyBootstrapStatic().path("events")) {
			if (event.path("id").asInt() != 1) continue;
			try {
				var year = OffsetDateTime.parse(event.path("deadline_time").asText()).getYear();
				return year + "-" + (year + 1);
			} catch (RuntimeException invalid) { break; }
		}
		throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FPL season information is unavailable. Please retry.");
	}

	private List<Team> teams(LeagueRegistrationService.RegisteredLeague league) {
		List<Team> teams;
		if (league.leagueType() == FplLeagueType.DRAFT) {
			teams = mapper.mapLeagueDetails(fpl.getLeagueDetails(league.fplLeagueId())).entries().stream()
					.map(entry -> new Team(entry.entryId(), String.valueOf(entry.leagueEntryId()), entry.entryName())).toList();
		} else {
			var root = league.scoringType() == FplLeagueScoring.H2H ? fpl.getClassicLeagueStandings(league.fplLeagueId()) : fpl.getClassicPointsLeagueStandings(league.fplLeagueId());
			if (root.path("standings").path("has_next").asBoolean()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FPL club list is incomplete.");
			teams = mapper.mapClassicLeagueEntries(root).stream().map(entry -> new Team(entry.entryId(), String.valueOf(entry.entryId()), entry.entryName())).toList();
		}
		if (teams.size() > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The maximum is 50 clubs.");
		return teams;
	}

	public List<LiveStandingView> official(LeagueRegistrationService.RegisteredLeague league, JsonNode root) {
		List<LiveStandingView> rows;
		if (league.leagueType() == FplLeagueType.DRAFT) {
			var details = mapper.mapLeagueDetails(root);
			rows = details.standings().stream().map(row -> new LiveStandingView(String.valueOf(row.leagueEntryId()), "", "",
					row.rank(), row.headToHeadPoints(), 0, row.pointsFor())).toList();
		} else {
			rows = mapper.mapClassicLeagueEntries(root).stream().map(row -> new LiveStandingView(String.valueOf(row.entryId()), row.playerName(), row.entryName(),
					row.rank(), row.total(), row.eventTotal(), row.pointsFor())).toList();
		}
		return adjust(league.id(), league.leagueType(), league.scoringType(), rows);
	}

	public LeagueLiveProjection.Projection adjustProjection(long leagueId, FplLeagueScoring scoring, LeagueLiveProjection.Projection projection) {
		return projection.withStandings(adjust(leagueId, projection.source(), scoring, projection.standings()));
	}

	public List<LiveStandingView> adjust(long leagueId, FplLeagueType type, FplLeagueScoring scoring, List<LiveStandingView> rows) {
		if (rows.isEmpty()) return rows;
		var revisionCount = jdbc.queryForObject("select count(*) from league_point_deduction_revision where league_id = ?", Long.class, leagueId);
		if (revisionCount == 0) return rows;
		var managerIds = rows.stream().map(LiveStandingView::teamId).collect(java.util.stream.Collectors.toSet());
		var deductions = latest(history(leagueId, currentSeason())).stream().filter(row -> !row.removed() && managerIds.contains(row.managerId())).toList();
		if (deductions.isEmpty()) return rows;
		var transfers = new HashMap<String, Integer>();
		if (scoring == FplLeagueScoring.TOTAL_POINTS && type == FplLeagueType.CLASSIC) {
			// FPL's total-points tie-break uses transfers, excluding wildcard/free-hit rounds.
			for (var row : rows) {
				var history = fpl.getEntryHistory(type, Long.parseLong(row.teamId()));
				if (history == null || !history.path("current").isArray())
					throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FPL transfer tie-break information is unavailable.");
				var ignored = new HashSet<Integer>();
				for (var chip : history.path("chips")) if (Set.of("wildcard", "freehit").contains(chip.path("name").asText())) ignored.add(chip.path("event").asInt());
				var count = 0;
				for (var round : history.path("current")) if (!ignored.contains(round.path("event").asInt())) {
					if (!round.path("event_transfers").isNumber()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FPL transfer tie-break information is unavailable.");
					count += round.path("event_transfers").asInt();
				}
				transfers.put(row.teamId(), count);
			}
		}
		return apply(rows, deductions, scoring == FplLeagueScoring.H2H, transfers);
	}

	static List<LiveStandingView> apply(List<LiveStandingView> rows, List<Revision> deductions, boolean h2h, Map<String, Integer> transfers) {
		var byManager = new HashMap<String, List<LiveStandingView.Deduction>>();
		for (var row : deductions) byManager.computeIfAbsent(row.managerId(), unused -> new ArrayList<>()).add(new LiveStandingView.Deduction(row.id(), row.amount(), row.note()));
		var adjusted = new ArrayList<LiveStandingView>();
		for (var row : rows) {
			var changes = List.copyOf(byManager.getOrDefault(row.teamId(), List.of()));
			var original = row.originalTotal() == null ? row.total() : row.originalTotal();
			adjusted.add(new LiveStandingView(row.teamId(), row.managerName(), row.teamName(), row.position(),
					original - changes.stream().mapToInt(LiveStandingView.Deduction::amount).sum(), row.gameweekPoints(), row.pointsFor(), original, changes));
		}
		Comparator<LiveStandingView> order = Comparator.comparingInt(LiveStandingView::total).reversed();
		if (h2h) order = order.thenComparing(Comparator.comparingInt(LiveStandingView::pointsFor).reversed());
		else if (!transfers.isEmpty()) order = order.thenComparingInt(row -> transfers.get(row.teamId()));
		adjusted.sort(order.thenComparingInt(LiveStandingView::position));
		var result = new ArrayList<LiveStandingView>();
		var rank = 0;
		for (int i = 0; i < adjusted.size(); i++) {
			var row = adjusted.get(i);
			if (i == 0 || order.compare(adjusted.get(i - 1), row) != 0) rank = i + 1;
			result.add(new LiveStandingView(row.teamId(), row.managerName(), row.teamName(), rank, row.total(), row.gameweekPoints(), row.pointsFor(), row.originalTotal(), row.deductions()));
		}
		return result;
	}

	private static void validate(String id, int amount, String note) {
		try {
			if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException();
		} catch (RuntimeException invalid) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid deduction ID.");
		}
		if (amount < 1 || amount > 100_000 || note == null || note.isBlank() || note.length() > 1000)
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a deduction of 1–100000 points and a note of 1–1000 characters.");
	}
	private static ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT, "This deduction changed. Refresh and try again."); }
	public record Team(long entryId, String managerId, String name) { }
	public record Revision(String id, int revision, long entryId, String managerId, String teamName, int amount, String note, boolean removed, Long actorUserId, String createdAt) { }
	public record Settings(String season, boolean premium, List<Team> teams, List<Revision> history) { }
}
