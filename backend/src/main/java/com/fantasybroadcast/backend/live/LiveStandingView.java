package com.fantasybroadcast.backend.live;

import java.util.List;

/** A championship row; gameweek and fantasy scores are never changed by local deductions. */
public record LiveStandingView(String teamId, String managerName, String teamName, int position,
		int total, int gameweekPoints, int pointsFor, Integer originalTotal, List<Deduction> deductions) {
	public LiveStandingView(String teamId, String managerName, String teamName, int position,
			int total, int gameweekPoints, int pointsFor) {
		this(teamId, managerName, teamName, position, total, gameweekPoints, pointsFor, total, List.of());
	}
	public record Deduction(String id, int amount, String note) { }
}
