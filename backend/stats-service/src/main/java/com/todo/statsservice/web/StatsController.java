package com.todo.statsservice.web;

import com.todo.statsservice.stats.StatsResponse;
import com.todo.statsservice.stats.StatsStore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Internal API, called only by the gateway (which takes the user id from the JWT). */
@RestController
@RequiredArgsConstructor
public class StatsController {

    private final StatsStore store;

    @GetMapping("/stats/{userId}")
    public StatsResponse stats(@PathVariable Long userId) {
        return store.forUser(userId);
    }
}
