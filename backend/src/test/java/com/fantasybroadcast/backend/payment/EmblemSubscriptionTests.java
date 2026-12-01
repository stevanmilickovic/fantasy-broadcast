package com.fantasybroadcast.backend.payment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fantasybroadcast.backend.customer.*;
import com.fantasybroadcast.backend.fpl.*;
import com.fantasybroadcast.backend.security.BroadcastSecurityProperties;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class EmblemSubscriptionTests {
	@Test void actualSubscriptionCancellationRenewalAndRefundGateRetainedImagesWithoutDisablingFreeAccess() throws Exception {
		var db = new BillingTestDatabase();
		db.jdbc.execute("alter table league add scoring_type varchar(20) default 'H2H'");
		db.jdbc.execute("alter table league add private_league boolean default true");
		db.jdbc.execute("create table league_registration (user_id bigint, league_id bigint)");
		db.jdbc.execute("create table league_team_emblem (league_id bigint, entry_id bigint, version varchar(36), image blob, primary key (league_id, entry_id))");
		var fpl = mock(FplDraftClient.class);
		when(fpl.getLeagueDetails(100)).thenReturn(db.json.readTree("{\"league_entries\":[{\"id\":42,\"entry_id\":9001,\"entry_name\":\"Club\"}]}"));
		var leagues = new LeagueRegistrationService(db.jdbc, fpl, new BroadcastSecurityProperties(), new LeagueEntitlementService(db.repository));
		var emblems = new TeamEmblemService(db.jdbc, leagues, new LeagueMembershipService(db.jdbc), fpl, new FplDraftMapper(), new TeamEmblemProcessor());
		var owner = new CurrentUser(1, "owner@example.com", "Owner", UserRole.USER);
		var fixtures = new SubscriptionTests();
		var now = Instant.now();
		var end = now.plusSeconds(3600);
		db.repository.saveSubscription(1, fixtures.subscription("active", "standard", now, end), BillingPlan.STANDARD);
		var bytes = new ByteArrayOutputStream();
		javax.imageio.ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), "png", bytes);
		emblems.upload(owner, 1, 9001, new MockMultipartFile("image", "crest.png", "image/png", bytes.toByteArray()));
		var version = db.jdbc.queryForObject("select version from league_team_emblem", String.class);
		var image = emblems.image(owner, 1, 9001, version);
		db.repository.saveSubscription(1, fixtures.subscription("canceled", "standard", now.plusSeconds(1), end), BillingPlan.STANDARD);
		assertThatThrownBy(() -> emblems.image(owner, 1, 9001, version)).hasMessageContaining("require Premium");
		var broadcasts = new SubscriptionService(db.repository, mock(PaddleClient.class), SubscriptionTests.properties(), mock(SubscriptionSyncService.class), leagues, db.operations);
		assertThatCode(() -> broadcasts.requireBroadcastAccess(owner, 1)).doesNotThrowAnyException();
		var renewed = (tools.jackson.databind.node.ObjectNode) fixtures.subscription("active", "standard", now.plusSeconds(2), end);
		renewed.put("id", "sub_renewed");
		db.repository.saveSubscription(1, renewed, BillingPlan.STANDARD);
		assertThat(emblems.image(owner, 1, 9001, version)).isEqualTo(image);
		db.repository.endRefundedAccess("sub_renewed");
		assertThatThrownBy(() -> emblems.image(owner, 1, 9001, version)).hasMessageContaining("require Premium");
		assertThat(db.jdbc.queryForObject("select count(*) from league_team_emblem", Integer.class)).isEqualTo(1);
		assertThatCode(() -> broadcasts.requireBroadcastAccess(owner, 1)).doesNotThrowAnyException();
	}
}
