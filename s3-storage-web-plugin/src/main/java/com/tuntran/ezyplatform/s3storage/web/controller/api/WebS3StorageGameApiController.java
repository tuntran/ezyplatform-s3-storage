package com.tuntran.ezyplatform.s3storage.web.controller.api;

import com.tuntran.ezyplatform.s3storage.web.response.WebS3StorageLeaderboardEntryResponse;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageLeaderboardService;
import com.tvd12.ezyhttp.server.core.annotation.Api;
import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.annotation.RequestParam;
import lombok.AllArgsConstructor;

import java.util.List;

@Api
@Controller("/api/v1/s3-storage")
@AllArgsConstructor
public class WebS3StorageGameApiController {

    private final WebS3StorageLeaderboardService leaderboardService;

    @DoGet("/leaderboard")
    public List<WebS3StorageLeaderboardEntryResponse> leaderboardGet(
        @RequestParam(value = "sortBy", defaultValue = "level") String sortBy,
        @RequestParam(value = "limit", defaultValue = "10") int limit
    ) {
        return leaderboardService.getLeaderboard(sortBy, Math.min(limit, 50));
    }
}
