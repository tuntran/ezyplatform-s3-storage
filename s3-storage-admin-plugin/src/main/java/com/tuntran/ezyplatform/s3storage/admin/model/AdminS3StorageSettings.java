package com.tuntran.ezyplatform.s3storage.admin.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class AdminS3StorageSettings {

    public static final String SETTING_NAME = "s3_storage_settings";
    public static final String HOME_PAGE_DEFAULT = "home";
    public static final String DEFAULT_PRIMARY_COLOR = "#6c4cf5";

    private Sections sections = new Sections();
    private String homePage = HOME_PAGE_DEFAULT;
    private String primaryColor = DEFAULT_PRIMARY_COLOR;
    private boolean showLanguageSwitcher = true;
    private Announcement announcement = new Announcement();
    private Game game = new Game();
    private Shop shop = new Shop();
    private Landing landing = new Landing();
    private Blog blog = new Blog();

    public void fillMissingParts() {
        if (sections == null) {
            sections = new Sections();
        }
        if (announcement == null) {
            announcement = new Announcement();
        }
        if (game == null) {
            game = new Game();
        }
        if (shop == null) {
            shop = new Shop();
        }
        if (landing == null) {
            landing = new Landing();
        }
        if (blog == null) {
            blog = new Blog();
        }
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Sections {
        private boolean game = true;
        private boolean landing = true;
        private boolean shop = true;
        private boolean blog = true;
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Announcement {
        private boolean enabled = true;
        private String text = "";
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Game {
        private String serverName = "Asia-1";
        private String socketUrl = "";
        private int moveSpeed = 230;
        private int maxMonsters = 24;
        private int monsterHpRate = 100;
        private int expRate = 100;
        private int goldRate = 100;
        private int respawnSeconds = 8;
        private int maxBots = 6;
        private boolean bossEnabled = true;
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Shop {
        private String currency = "USD";
        private double shippingFee = 4.99;
        private double freeShippingThreshold = 50;
        private boolean codEnabled = true;
        private boolean bankTransferEnabled = true;
        private boolean cardEnabled = true;
        private boolean couponEnabled = true;
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Landing {
        private String heroTitle = "";
        private String heroSubtitle = "";
        private String ctaText = "";
        private boolean showPricing = true;
        private boolean showTestimonials = true;
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Blog {
        private int postsPerPage = 6;
        private boolean showComments = true;
        private boolean showAuthor = true;
    }
}
