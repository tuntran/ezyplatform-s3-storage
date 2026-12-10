package com.tuntran.ezyplatform.s3storage.admin.validator;

import com.tuntran.ezyplatform.s3storage.admin.model.AdminS3StorageSettings;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

@EzySingleton
public class AdminS3StorageSettingsValidator {

    private static final String ERROR_INVALID = "invalid";
    private static final String ERROR_REQUIRED = "required";
    private static final String ERROR_TOO_LONG = "tooLong";
    private static final String COLOR_PATTERN = "^#[0-9a-fA-F]{6}$";
    private static final List<String> HOME_PAGES = Arrays.asList(
        "home",
        "game",
        "landing",
        "shop",
        "blog"
    );
    private static final List<String> CURRENCIES = Arrays.asList(
        "USD",
        "EUR",
        "VND"
    );

    public void validate(AdminS3StorageSettings settings) {
        settings.fillMissingParts();
        Map<String, String> errors = new HashMap<>();
        validateAppearance(settings, errors);
        validateGame(settings.getGame(), errors);
        validateShop(settings.getShop(), errors);
        validateLanding(settings.getLanding(), errors);
        validateBlog(settings.getBlog(), errors);
        if (!errors.isEmpty()) {
            throw new HttpBadRequestException(errors);
        }
    }

    private void validateAppearance(
        AdminS3StorageSettings settings,
        Map<String, String> errors
    ) {
        if (!HOME_PAGES.contains(settings.getHomePage())) {
            errors.put("homePage", ERROR_INVALID);
        }
        String primaryColor = settings.getPrimaryColor();
        if (primaryColor == null || !primaryColor.matches(COLOR_PATTERN)) {
            errors.put("primaryColor", ERROR_INVALID);
        }
        String text = settings.getAnnouncement().getText();
        if (text != null && text.length() > 160) {
            errors.put("announcement.text", ERROR_TOO_LONG);
        }
    }

    private void validateGame(
        AdminS3StorageSettings.Game game,
        Map<String, String> errors
    ) {
        if (isBlank(game.getServerName())) {
            errors.put("game.serverName", ERROR_REQUIRED);
        } else if (game.getServerName().length() > 30) {
            errors.put("game.serverName", ERROR_TOO_LONG);
        }
        String socketUrl = game.getSocketUrl();
        if (!isBlank(socketUrl)
            && !socketUrl.startsWith("ws://")
            && !socketUrl.startsWith("wss://")
        ) {
            errors.put("game.socketUrl", ERROR_INVALID);
        }
        validateRange(errors, "game.moveSpeed", game.getMoveSpeed(), 100, 500);
        validateRange(errors, "game.maxMonsters", game.getMaxMonsters(), 1, 100);
        validateRange(errors, "game.monsterHpRate", game.getMonsterHpRate(), 10, 500);
        validateRange(errors, "game.expRate", game.getExpRate(), 10, 1000);
        validateRange(errors, "game.goldRate", game.getGoldRate(), 10, 1000);
        validateRange(errors, "game.respawnSeconds", game.getRespawnSeconds(), 1, 120);
        validateRange(errors, "game.maxBots", game.getMaxBots(), 0, 8);
    }

    private void validateShop(
        AdminS3StorageSettings.Shop shop,
        Map<String, String> errors
    ) {
        if (!CURRENCIES.contains(shop.getCurrency())) {
            errors.put("shop.currency", ERROR_INVALID);
        }
        if (shop.getShippingFee() < 0 || shop.getShippingFee() > 100) {
            errors.put("shop.shippingFee", ERROR_INVALID);
        }
        double threshold = shop.getFreeShippingThreshold();
        if (threshold < 0 || threshold > 10000) {
            errors.put("shop.freeShippingThreshold", ERROR_INVALID);
        }
        if (!shop.isCodEnabled() && !shop.isBankTransferEnabled() && !shop.isCardEnabled()) {
            errors.put("shop.paymentMethods", ERROR_REQUIRED);
        }
    }

    private void validateLanding(
        AdminS3StorageSettings.Landing landing,
        Map<String, String> errors
    ) {
        validateLength(errors, "landing.heroTitle", landing.getHeroTitle(), 80);
        validateLength(errors, "landing.heroSubtitle", landing.getHeroSubtitle(), 240);
        validateLength(errors, "landing.ctaText", landing.getCtaText(), 30);
    }

    private void validateBlog(
        AdminS3StorageSettings.Blog blog,
        Map<String, String> errors
    ) {
        validateRange(errors, "blog.postsPerPage", blog.getPostsPerPage(), 1, 24);
    }

    private void validateRange(
        Map<String, String> errors,
        String field,
        int value,
        int min,
        int max
    ) {
        if (value < min || value > max) {
            errors.put(field, ERROR_INVALID);
        }
    }

    private void validateLength(
        Map<String, String> errors,
        String field,
        String value,
        int maxLength
    ) {
        if (value != null && value.length() > maxLength) {
            errors.put(field, ERROR_TOO_LONG);
        }
    }
}
