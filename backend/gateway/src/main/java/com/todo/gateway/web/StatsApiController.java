package com.todo.gateway.web;

import com.todo.gateway.client.StatsServiceClient;
import com.todo.gateway.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public, JWT-protected: statistics of the calling user (from stats-service). */
@RestController
@RequiredArgsConstructor
public class StatsApiController {

    private final StatsServiceClient stats;

    @GetMapping("/api/stats")
    public ResponseEntity<byte[]> myStats(@AuthenticationPrincipal AuthenticatedUser user) {
        return stats.statsFor(user.userId());
    }
}
