package com.tuntran.ezyplatform.s3storage.web.service;

import com.tuntran.ezyplatform.s3storage.web.response.WebS3StorageLeaderboardEntryResponse;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@EzySingleton
public class WebS3StorageLeaderboardService {

    public static final String SORT_BY_KILLS = "kills";
    public static final String SORT_BY_GOLD = "gold";

    private static final List<WebS3StorageLeaderboardEntryResponse> ENTRIES =
        Arrays.asList(
            newEntry("MoonWalker", "Orbit Riders", 28, 4821, 98200, 140),
            newEntry("StarChimp", "Banana Republic", 26, 4410, 120400, 40),
            newEntry("LunaMonkey", "Orbit Riders", 25, 3982, 76100, 300),
            newEntry("Kong99", "Crater Crew", 23, 3570, 64800, 0),
            newEntry("BananaKnight", "Banana Republic", 22, 3311, 88300, 200),
            newEntry("Cosmo_VN", "Saigon Stars", 21, 2987, 51200, 20),
            newEntry("OrbitApe", "Crater Crew", 19, 2540, 47900, 110),
            newEntry("MochiMonk", "Saigon Stars", 18, 2311, 39400, 260)
        );

    public List<WebS3StorageLeaderboardEntryResponse> getLeaderboard(
        String sortBy,
        int limit
    ) {
        Comparator<WebS3StorageLeaderboardEntryResponse> comparator =
            Comparator.comparingInt(WebS3StorageLeaderboardEntryResponse::getLevel);
        if (SORT_BY_KILLS.equals(sortBy)) {
            comparator = Comparator.comparingLong(
                WebS3StorageLeaderboardEntryResponse::getKills
            );
        } else if (SORT_BY_GOLD.equals(sortBy)) {
            comparator = Comparator.comparingLong(
                WebS3StorageLeaderboardEntryResponse::getGold
            );
        }
        AtomicInteger rank = new AtomicInteger();
        return ENTRIES
            .stream()
            .sorted(comparator.reversed())
            .limit(Math.max(1, limit))
            .map(it -> new WebS3StorageLeaderboardEntryResponse(
                rank.incrementAndGet(),
                it.getName(),
                it.getGuild(),
                it.getLevel(),
                it.getKills(),
                it.getGold(),
                it.getAvatarHue()
            ))
            .collect(Collectors.toList());
    }

    private static WebS3StorageLeaderboardEntryResponse newEntry(
        String name,
        String guild,
        int level,
        long kills,
        long gold,
        int avatarHue
    ) {
        return new WebS3StorageLeaderboardEntryResponse(
            0,
            name,
            guild,
            level,
            kills,
            gold,
            avatarHue
        );
    }
}
