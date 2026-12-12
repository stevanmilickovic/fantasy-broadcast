package com.fantasybroadcast.backend.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

import com.fantasybroadcast.backend.fpl.FplDraftClient;
import com.fantasybroadcast.backend.fpl.FplDraftMapper;
import com.fantasybroadcast.backend.fpl.FplLeagueScoring;
import com.fantasybroadcast.backend.fpl.FplLeagueType;
import com.fantasybroadcast.backend.narration.BroadcastNarrationRepository;
import com.fantasybroadcast.backend.narration.NarrationJobService;
import com.fantasybroadcast.backend.narration.NarrationProperties;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

class SharedBroadcastPollingTests {

	private final ObjectMapper json = new ObjectMapper();
	private final FplDraftClient client = mock(FplDraftClient.class);
	private MockLiveStateService service;
	private final com.fantasybroadcast.backend.customer.LeagueDeductionService deductions = mock(com.fantasybroadcast.backend.customer.LeagueDeductionService.class);
	private final LeagueLiveUpdates updates = new LeagueLiveUpdates();
	private ObjectNode bootstrap;

	@BeforeEach
	void setUp() throws Exception {
		bootstrap = (ObjectNode) read("bootstrap-static.sample.json");
		bootstrap.putArray("events").addObject().put("id", 1).put("is_current", true);
		when(client.getCurrentFantasyBootstrapStatic()).thenReturn(bootstrap);
		when(client.getCurrentDraftBootstrapStatic()).thenReturn(bootstrap);
		when(client.getLeagueDetails(anyLong())).thenReturn(read("draft-league-details.sample.json"));
		when(client.getEntryEvent(anyLong(), anyInt())).thenReturn(read("entry-event.sample.json"));
		when(client.getFantasyEntryEvent(anyLong(), anyInt())).thenReturn(read("entry-event.sample.json"));
		var draftPoints = (ObjectNode) read("draft-event-live.sample.json");
		((ObjectNode)draftPoints.path("elements")).putObject("3").putObject("stats").put("minutes",0).put("total_points",0);
		var classicPoints = (ObjectNode) read("event-live.sample.json");
		((tools.jackson.databind.node.ArrayNode)classicPoints.path("elements")).addObject().put("id",3).putObject("stats").put("minutes",0).put("total_points",0);
		when(client.getCurrentPoints(eq(FplLeagueType.DRAFT), anyInt())).thenReturn(new FplDraftClient.SourceJson(draftPoints, Instant.now()));
		when(client.getCurrentPoints(eq(FplLeagueType.CLASSIC), anyInt())).thenReturn(new FplDraftClient.SourceJson(classicPoints, Instant.now()));
		when(client.getCurrentFixtures()).thenReturn(new FplDraftClient.SourceJson(json.readTree("[]"), Instant.now()));
		when(client.getClassicPointsLeagueStandings(anyLong())).thenReturn(read("classic-h2h-standings.sample.json"));
		var beans = new StaticListableBeanFactory();
		when(deductions.adjust(anyLong(), any(), any(), anyList())).thenAnswer(call -> call.getArgument(3));
		beans.addBean("deductions", deductions);
		service = new MockLiveStateService(json, client, new FplDraftMapper(),
				beans.getBeanProvider(NarrationJobService.class), beans.getBeanProvider(BroadcastNarrationRepository.class),
				beans.getBeanProvider(NarrationProperties.class), beans.getBeanProvider(BroadcastNotificationRepository.class), updates, beans.getBeanProvider(com.fantasybroadcast.backend.customer.LeagueDeductionService.class));
	}

	@AfterEach
	void stop() {
		if (service != null) service.shutdown();
	}

	@Test
	void championshipDeductionsReachBothLiveFeedsWithoutAffectingOtherRegistrationsOrGameweekScores() {
		when(deductions.adjust(eq(1L), any(), any(), anyList())).thenAnswer(call -> {
			java.util.List<LiveStandingView> rows = call.getArgument(3);
			return rows.stream().map(row -> new LiveStandingView(row.teamId(), row.managerName(), row.teamName(), row.position(),
					row.total() - 3, row.gameweekPoints(), row.pointsFor(), row.total(),
					java.util.List.of(new LiveStandingView.Deduction("test", 3, "Reason")))).toList();
		});
		service.startRealForLeague(1, 100, FplLeagueType.DRAFT, FplLeagueScoring.H2H, false, false);
		service.startRealForLeague(2, 100, FplLeagueType.DRAFT, FplLeagueScoring.H2H, false, false);
		var adjusted = service.currentState(1);
		var other = service.currentState(2);
		assertThat(adjusted.standings()).isNotEmpty().isEqualTo(updates.current(1).standings());
		assertThat(adjusted.standings().getFirst().total()).isEqualTo(other.standings().getFirst().total() - 3);
		assertThat(adjusted.standings().getFirst().gameweekPoints()).isEqualTo(other.standings().getFirst().gameweekPoints());
		assertThat(adjusted.matchups()).isEqualTo(other.matchups());
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		assertThat(service.currentState(1).standings().getFirst().total()).isEqualTo(adjusted.standings().getFirst().total());
	}

	@Test
	void allLeaguesShareOnePollerAndOnePlayerSnapshotPerTypeInEachCycle() {
		start(1, FplLeagueType.DRAFT);
		var poller = ReflectionTestUtils.getField(service, "leaguePollTask");
		start(2, FplLeagueType.DRAFT);
		start(3, FplLeagueType.CLASSIC);
		start(4, FplLeagueType.CLASSIC);
		assertThat(ReflectionTestUtils.getField(service, "leaguePollTask")).isSameAs(poller);
		verify(client, times(1)).getCurrentPoints(FplLeagueType.DRAFT, 1);
		verify(client, times(1)).getCurrentPoints(FplLeagueType.CLASSIC, 1);
		clearInvocations(client);

		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");

		verify(client, times(1)).getCurrentPoints(FplLeagueType.DRAFT, 1);
		verify(client, times(1)).getCurrentPoints(FplLeagueType.CLASSIC, 1);
		verify(client, never()).getLeagueDetails(anyLong());
		verify(client, never()).getEntryEvent(anyLong(), anyInt());
		verify(client, never()).getFantasyEntryEvent(anyLong(), anyInt());
		for (long key = 1; key <= 4; key++) assertThat(service.currentState(key).sequence().currentStep()).isEqualTo(1);
	}

	@Test
	void joiningViewersAndStoppingBroadcastsDoNotCreateAdditionalRequests() {
		start(1, FplLeagueType.DRAFT);
		assertThat(updates.current(1).gameweek()).isEqualTo(service.currentState(1).gameweek());
		assertThat(updates.current(1).scoresUnavailableReason()).contains("complete current-gameweek lineups");
		assertThat(updates.current(1).managerScores()).isEmpty();
		clearInvocations(client);
		start(1, FplLeagueType.DRAFT);
		verifyNoInteractions(client);
		service.stopLeagueSessions();
		assertThat(updates.current(1)).isNull();
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		verifyNoInteractions(client);
		assertThat(ReflectionTestUtils.getField(service, "leaguePollTask")).isNull();
	}

	@Test
	void cachedAvailabilityReachesBothLeagueTypesAndSurvivesAutomaticSubstitution() {
		((ObjectNode) bootstrap.path("elements").get(0)).put("status", "d").put("chance_of_playing_next_round", 75).put("news", "Knock");
		start(1, FplLeagueType.DRAFT);
		start(2, FplLeagueType.CLASSIC);
		for (long key = 1; key <= 2; key++) {
			var player = service.currentState(key).teams().stream().flatMap(team -> java.util.stream.Stream.concat(team.activePlayers().stream(), team.benchPlayers().stream()))
					.filter(candidate -> candidate.id().equals("328")).findFirst().orElseThrow();
			assertThat(player.availability()).isEqualTo(new com.fantasybroadcast.backend.fpl.FplPlayer.Availability("d", null, 75, "Knock"));
			PlayerView substituted = ReflectionTestUtils.invokeMethod(service, "markAutoSubstituted", player);
			assertThat(substituted.availability()).isEqualTo(player.availability());
		}
	}

	@Test
	void operationalSuspensionKeepsTheSharedPollerUntilTheLastLeagueEnds() {
		start(1, FplLeagueType.DRAFT);
		start(2, FplLeagueType.DRAFT);
		var poller = ReflectionTestUtils.getField(service, "leaguePollTask");
		service.updateLeagueEntitlement(1, false, false);
		assertThat(ReflectionTestUtils.getField(service, "leaguePollTask")).isSameAs(poller);
		clearInvocations(client);
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		verify(client, times(1)).getCurrentPoints(FplLeagueType.DRAFT, 1);
		assertThat(service.currentState(2).sequence().currentStep()).isEqualTo(1);
		service.updateLeagueEntitlement(2, false, false);
		assertThat(ReflectionTestUtils.getField(service, "leaguePollTask")).isNull();
		clearInvocations(client);
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		verifyNoInteractions(client);
	}

	@Test
	void losingNarrationKeepsBroadcastAndLeagueStreamsRunning() throws Exception {
		start(1, FplLeagueType.DRAFT);
		var emitter = service.connectStream(1L);
		var leagueEmitter = updates.connect(1, () -> { });
		var poller = ReflectionTestUtils.getField(service, "leaguePollTask");
		service.updateLeagueNarration(1, true, true);
		service.updateLeagueNarration(1, false, false);
		assertThat(ReflectionTestUtils.getField(service, "leaguePollTask")).isSameAs(poller);
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		assertThat(service.currentState(1).sequence().currentStep()).isEqualTo(1);
		assertThat(updates.current(1)).isNotNull();
		assertThat(ReflectionTestUtils.getField(emitter, "complete")).isEqualTo(false);
		assertThat(ReflectionTestUtils.getField(leagueEmitter, "complete")).isEqualTo(false);
		var sessions = (Map<?, ?>) ReflectionTestUtils.getField(service, "leagueSessions");
		assertThat(ReflectionTestUtils.getField(sessions.get(1L), "aiNarrationEnabled")).isEqualTo(false);
		assertThat(ReflectionTestUtils.getField(sessions.get(1L), "voiceNarrationEnabled")).isEqualTo(false);
	}

	@Test
	void registrationsOfTheSameSourceHaveIndependentBroadcastSessions() {
		service.startRealForLeague(1, 100, FplLeagueType.DRAFT, FplLeagueScoring.H2H, true, true);
		service.startRealForLeague(2, 100, FplLeagueType.DRAFT, FplLeagueScoring.H2H, false, false);
		service.updateLeagueEntitlement(1, false, false);
		assertThat(updates.current(1)).isNull();
		assertThat(updates.current(2)).isNotNull();
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		assertThat(service.currentState(2).sequence().currentStep()).isEqualTo(1);
	}

	@Test
	void compositionRefreshHandlesANewGameweekWithoutInventingNegativePointChanges() {
		start(1, FplLeagueType.DRAFT);
		var sessions = ReflectionTestUtils.getField(service, "leagueSessions");
		if (!(sessions instanceof Map<?, ?> map)) throw new AssertionError("Expected league sessions");
		ReflectionTestUtils.setField(map.get(1L), "snapshotLoadedAt", Instant.EPOCH);
		bootstrap.putArray("events").addObject().put("id", 2).put("is_current", true);

		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");

		assertThat(service.currentState(1).gameweek()).isEqualTo(2);
		assertThat(service.currentState(1).events()).isEmpty();
		verify(client, times(4)).getLeagueDetails(101);
		verify(client).getEntryEvent(9001, 2);
		verify(client).getCurrentPoints(FplLeagueType.DRAFT, 2);
	}

	@Test
	void aFailedDraftFeedDoesNotStopClassicLeaguesOrFutureCycles() {
		start(1, FplLeagueType.DRAFT);
		start(2, FplLeagueType.CLASSIC);
		when(client.getCurrentPoints(FplLeagueType.DRAFT, 1)).thenThrow(new IllegalStateException("Upstream unavailable"));
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		assertThat(service.currentState(1).status().message()).contains("failed");
		assertThat(service.currentState(2).sequence().currentStep()).isEqualTo(1);
		ReflectionTestUtils.invokeMethod(service, "pollLeagueSessions");
		assertThat(service.currentState(2).sequence().currentStep()).isEqualTo(2);
	}

	private void start(long key, FplLeagueType type) {
		service.startRealForLeague(key, key + 100, type, FplLeagueScoring.TOTAL_POINTS, false, false);
	}

	private JsonNode read(String name) throws Exception {
		try (var input = new ClassPathResource("fpl/" + name).getInputStream()) { return json.readTree(input); }
	}
}
