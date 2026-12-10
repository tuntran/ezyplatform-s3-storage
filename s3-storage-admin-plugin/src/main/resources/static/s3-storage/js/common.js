var smAdmin = window.smAdmin || {};

smAdmin.BASE_PATH = "/s3-storage";
smAdmin.SETTINGS_API_URL = smAdmin.BASE_PATH + "/api/v1/settings";
smAdmin.IMAGE_DIR = smAdmin.BASE_PATH + "/images/";
smAdmin.messages = smAdmin.messages || {};

smAdmin.DEFAULT_SETTINGS = {
    sections: {
        game: true,
        landing: true,
        shop: true,
        blog: true
    },
    homePage: "home",
    primaryColor: "#6c4cf5",
    showLanguageSwitcher: true,
    announcement: {
        enabled: true,
        text: ""
    },
    game: {
        serverName: "Asia-1",
        socketUrl: "",
        moveSpeed: 230,
        maxMonsters: 24,
        monsterHpRate: 100,
        expRate: 100,
        goldRate: 100,
        respawnSeconds: 8,
        maxBots: 6,
        bossEnabled: true
    },
    shop: {
        currency: "USD",
        shippingFee: 4.99,
        freeShippingThreshold: 50,
        codEnabled: true,
        bankTransferEnabled: true,
        cardEnabled: true,
        couponEnabled: true
    },
    landing: {
        heroTitle: "",
        heroSubtitle: "",
        ctaText: "",
        showPricing: true,
        showTestimonials: true
    },
    blog: {
        postsPerPage: 6,
        showComments: true,
        showAuthor: true
    }
};

smAdmin.CURRENCIES = {
    USD: {rate: 1, symbol: "$", prefix: true, decimals: 2},
    EUR: {rate: 0.92, symbol: "€", prefix: true, decimals: 2},
    VND: {rate: 25000, symbol: "₫", prefix: false, decimals: 0}
};

smAdmin.SECTIONS = [
    {key: "game", image: "monkey-dash.png"},
    {key: "landing", image: "monkey-waving.png"},
    {key: "shop", image: "monkey-happy.png"},
    {key: "blog", image: "monkey-thinking.png"}
];

smAdmin.msg = function (key) {
    var template = smAdmin.messages[key];
    var args = Array.prototype.slice.call(arguments, 1);
    if (template == null || template === "") {
        return key;
    }
    return String(template).replace(/\{(\d+)\}/g, function (match, index) {
        var value = args[Number(index)];
        return value === undefined ? match : String(value);
    });
};

smAdmin.mergeDeep = function (target, source) {
    Object.keys(source || {}).forEach(function (key) {
        var value = source[key];
        if (value && typeof value === "object" && !Array.isArray(value)) {
            target[key] = smAdmin.mergeDeep(target[key] || {}, value);
        } else {
            target[key] = value;
        }
    });
    return target;
};

smAdmin.cloneDefaults = function () {
    return smAdmin.mergeDeep({}, smAdmin.DEFAULT_SETTINGS);
};

smAdmin.normalizeSettings = function (settings) {
    return smAdmin.mergeDeep(smAdmin.cloneDefaults(), settings || {});
};

smAdmin.escapeHtml = function (value) {
    return String(value == null ? "" : value)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
};

smAdmin.getPath = function (object, path) {
    return path.split(".").reduce(function (current, key) {
        return current == null ? undefined : current[key];
    }, object);
};

smAdmin.setPath = function (object, path, value) {
    var keys = path.split(".");
    var lastKey = keys.pop();
    var target = keys.reduce(function (current, key) {
        current[key] = current[key] || {};
        return current[key];
    }, object);
    target[lastKey] = value;
};

smAdmin.isHexColor = function (value) {
    return /^#[0-9a-f]{6}$/i.test(value || "");
};

smAdmin.formatNumber = function (value, decimals) {
    var digits = decimals || 0;
    return Number(value).toLocaleString("en-US", {
        minimumFractionDigits: digits,
        maximumFractionDigits: digits
    });
};

smAdmin.formatCompact = function (value) {
    var abs = Math.abs(value);
    var units = [
        {size: 1e9, suffix: "B"},
        {size: 1e6, suffix: "M"},
        {size: 1e3, suffix: "K"}
    ];
    for (var i = 0; i < units.length; i++) {
        if (abs >= units[i].size) {
            return parseFloat((value / units[i].size).toFixed(1)) + units[i].suffix;
        }
    }
    return String(parseFloat(value.toFixed(1)));
};

smAdmin.getCurrency = function (code) {
    var currencyCode = code || (smAdmin.settings && smAdmin.settings.shop.currency);
    return smAdmin.CURRENCIES[currencyCode] || smAdmin.CURRENCIES.USD;
};

smAdmin.formatCurrencyValue = function (value, options) {
    var opts = options || {};
    var currency = smAdmin.getCurrency(opts.currency);
    var text = opts.compact
        ? smAdmin.formatCompact(value)
        : smAdmin.formatNumber(value, opts.decimals != null ? opts.decimals : currency.decimals);
    return currency.prefix ? currency.symbol + text : text + " " + currency.symbol;
};

smAdmin.formatMoney = function (usd, options) {
    var opts = options || {};
    var value = usd * smAdmin.getCurrency(opts.currency).rate;
    return smAdmin.formatCurrencyValue(value, opts);
};

smAdmin.pad = function (value) {
    return value < 10 ? "0" + value : String(value);
};

smAdmin.webLink = function (path) {
    return String(smAdmin.webUrl || "").replace(/\/+$/, "") + (path || "");
};

smAdmin.getSectionName = function (key) {
    return smAdmin.msg("section_" + key);
};

smAdmin.getSectionProduct = function (key) {
    return smAdmin.msg("product_" + key);
};

smAdmin.findSection = function (key) {
    return smAdmin.SECTIONS.filter(function (section) {
        return section.key === key;
    })[0];
};

smAdmin.toast = function (type, title, body) {
    var classes = {
        success: "bg-success",
        error: "bg-danger",
        warning: "bg-warning",
        info: "bg-info"
    };
    ezyadmin.shortToast(
        classes[type] || classes.info,
        smAdmin.escapeHtml(title),
        smAdmin.escapeHtml(body)
    );
};
