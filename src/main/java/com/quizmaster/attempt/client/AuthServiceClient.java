package com.quizmaster.attempt.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Internal API of auth-service (Eureka + Feign, never through the gateway).
 * Used to put names on leaderboard rows; callers must cope with failure.
 */
@FeignClient(name = "quizmaster-auth-service", path = "/api/internal")
public interface AuthServiceClient {

    record UserSummary(Long id, String uuid, String fullName, String displayName, String profilePictureUrl) {}

    @GetMapping("/users")
    List<UserSummary> getUsersByIds(@RequestParam("ids") List<Long> ids);
}
