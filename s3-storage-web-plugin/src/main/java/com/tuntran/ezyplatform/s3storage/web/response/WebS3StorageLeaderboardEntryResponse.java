package com.tuntran.ezyplatform.s3storage.web.response;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class WebS3StorageLeaderboardEntryResponse {
    private final int rank;
    private final String name;
    private final String guild;
    private final int level;
    private final long kills;
    private final long gold;
    private final int avatarHue;
}
