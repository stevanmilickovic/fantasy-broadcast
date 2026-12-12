package com.fantasybroadcast.backend.api;

import com.fantasybroadcast.backend.customer.LeagueDeductionService;
import com.fantasybroadcast.backend.customer.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("db & !test")
@RequestMapping("/api/customer/leagues/{leagueId}/deductions")
@CrossOrigin(origins = "${BROADCAST_ALLOWED_ORIGIN:http://localhost:5173}")
public class LeagueDeductionController {
	private final SessionService sessions;
	private final LeagueDeductionService deductions;
	public LeagueDeductionController(SessionService sessions, LeagueDeductionService deductions) {
		this.sessions = sessions;
		this.deductions = deductions;
	}
	@GetMapping
	public ResponseEntity<LeagueDeductionService.Settings> settings(HttpServletRequest request, @PathVariable @Positive long leagueId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(deductions.settings(sessions.require(request), leagueId));
	}
	@PostMapping
	public void create(HttpServletRequest request, @PathVariable @Positive long leagueId, @Valid @RequestBody Create body) {
		deductions.save(sessions.require(request), leagueId, body.season(), body.id(), null, body.entryId(), body.amount(), body.note());
	}
	@PutMapping("/{id}")
	public void edit(HttpServletRequest request, @PathVariable @Positive long leagueId, @PathVariable String id, @Valid @RequestBody Edit body) {
		deductions.save(sessions.require(request), leagueId, body.season(), id, body.revision(), body.entryId(), body.amount(), body.note());
	}
	@DeleteMapping("/{id}")
	public void remove(HttpServletRequest request, @PathVariable @Positive long leagueId, @PathVariable String id, @RequestParam @Positive int revision, @RequestParam String season) {
		deductions.remove(sessions.require(request), leagueId, season, id, revision);
	}
	public record Create(@NotBlank String season, @NotBlank String id, @Positive long entryId, @Min(1) @Max(100000) int amount, @NotBlank @Size(max = 1000) String note) { }
	public record Edit(@NotBlank String season, @Positive int revision, @Positive long entryId, @Min(1) @Max(100000) int amount, @NotBlank @Size(max = 1000) String note) { }
}
