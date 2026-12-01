package com.fantasybroadcast.backend.payment;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("db & !test")
public class LeagueEntitlementService {
	private final BillingRepository repository;

	public LeagueEntitlementService(BillingRepository repository) {
		this.repository = repository;
	}

	public Map<Long, Capabilities> forLeagues(List<Long> leagueIds) {
		var now = Instant.now();
		return repository.forLeagues(leagueIds).stream().collect(Collectors.toMap(
				BillingRepository.Subscription::leagueId, subscription -> capabilities(subscription, now)));
	}

	public static Capabilities capabilities(BillingRepository.Subscription subscription, Instant now) {
		var premium = subscription != null && subscription.accessible(now);
		var narration = premium && subscription.effectivePlan(now) == BillingPlan.AI_BROADCASTER;
		return new Capabilities(premium, narration, narration);
	}

	public record Capabilities(boolean premium, boolean aiNarration, boolean voiceNarration) { }
}
