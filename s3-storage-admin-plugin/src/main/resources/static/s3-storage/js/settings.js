var smAdmin = window.smAdmin || {};

smAdmin.SETTINGS_TABS = ["appearance", "game", "shop", "landing", "blog"];
smAdmin.PAYMENT_METHODS_ERROR_KEY = "shop.paymentMethods";

smAdmin.initSettings = function () {
    smAdmin.settings = smAdmin.normalizeSettings(smAdmin.settings);
    smAdmin.saving = false;
    smAdmin.homePageOptions = $("#smHomePage option").map(function () {
        return {value: this.value, text: $(this).text()};
    }).get();
    smAdmin.fillSettingsForm(smAdmin.settings);
    smAdmin.bindSettingsEvents();
    smAdmin.restoreSettingsTab();
    window.addEventListener("hashchange", smAdmin.restoreSettingsTab);
    window.addEventListener("beforeunload", function (event) {
        if (smAdmin.settingsDirty) {
            event.preventDefault();
            event.returnValue = "";
        }
    });
    ezyadmin.onSaveButtonClick = function () {
        smAdmin.saveSettings();
    };
};

smAdmin.sectionInput = function (key) {
    return $('[data-sm-field="sections.' + key + '"]');
};

smAdmin.fillSettingsForm = function (settings) {
    $("[data-sm-field]").each(function () {
        var input = $(this);
        var value = smAdmin.getPath(settings, input.attr("data-sm-field"));
        if (input.is(":checkbox")) {
            input.prop("checked", value === true);
        } else {
            input.val(value == null ? "" : value);
        }
    });
    smAdmin.refreshHomePageOptions(settings.homePage);
    $("#smGameMoveSpeedRange").val(settings.game.moveSpeed);
    $("#smPrimaryColorPicker").val(smAdmin.isHexColor(settings.primaryColor)
        ? settings.primaryColor.toLowerCase()
        : smAdmin.DEFAULT_SETTINGS.primaryColor);
    smAdmin.clearValidation();
    smAdmin.refreshSettingsUi();
    smAdmin.setDirty(false);
};

smAdmin.refreshHomePageOptions = function (selected) {
    var select = $("#smHomePage");
    var current = selected || select.val();
    select.empty();
    smAdmin.homePageOptions.forEach(function (option) {
        if (option.value !== "home" && !smAdmin.sectionInput(option.value).prop("checked")) {
            return;
        }
        select.append($("<option>").val(option.value).text(option.text));
    });
    var available = select.find("option").filter(function () {
        return this.value === current;
    }).length > 0;
    select.val(available ? current : "home");
    $("#smHomePageNotice").toggleClass("d-none", available || !current || current === "home");
};

smAdmin.refreshSettingsUi = function () {
    smAdmin.SECTIONS.forEach(function (section) {
        var enabled = smAdmin.sectionInput(section.key).prop("checked");
        $('[data-sm-section-card="' + section.key + '"]').toggleClass("is-off", !enabled);
        $('[data-sm-section-state="' + section.key + '"]').text(enabled ? smAdmin.msg("enabled") : smAdmin.msg("disabled"));
        $('[data-sm-off-notice="' + section.key + '"]').toggleClass("d-none", enabled);
    });
    var colorText = $.trim($("#smPrimaryColor").val());
    var color = smAdmin.isHexColor(colorText) ? colorText.toLowerCase() : $("#smPrimaryColorPicker").val();
    $(".sm-color-swatch").each(function () {
        var swatch = $(this);
        var active = swatch.attr("data-sm-color").toLowerCase() === color;
        swatch.toggleClass("active", active).attr("aria-pressed", String(active));
    });
    var announcementInput = $("#smAnnouncementText");
    var announcementEnabled = $("#smAnnouncementEnabled").prop("checked");
    var announcementText = $.trim(announcementInput.val()) || announcementInput.attr("placeholder") || "";
    $("#smPreviewAnnouncement")
        .text(announcementText)
        .css("background", "linear-gradient(90deg, " + color + ", #ff5d8f)")
        .toggleClass("d-none", !announcementEnabled || !announcementText);
    $("#smPreviewButton").css("background", color);
    $("#smPreviewLink").css("color", color);
    announcementInput.prop("disabled", !announcementEnabled);
    var currency = $("#smShopCurrency").val();
    [["#smShopShippingFee", "#smShopShippingFeeHint"], ["#smShopFreeShippingThreshold", "#smShopFreeShippingThresholdHint"]].forEach(function (pair) {
        var amount = Number($(pair[0]).val());
        $(pair[1]).text(currency === "USD" || !isFinite(amount)
            ? ""
            : smAdmin.msg("shown_on_website_as", smAdmin.formatMoney(amount, {currency: currency})));
    });
};

smAdmin.setDirty = function (dirty) {
    smAdmin.settingsDirty = dirty;
    $("#smDirtyBadge").toggleClass("d-none", !dirty);
};

smAdmin.setSaving = function (saving) {
    smAdmin.saving = saving;
    $("#smSaveButton, #ezySaveButton, #smResetConfirmButton").prop("disabled", saving);
};

smAdmin.bindSettingsEvents = function () {
    var form = $("#smSettingsForm");
    form.on("input change", "input, select, textarea", function () {
        var input = $(this);
        smAdmin.setDirty(true);
        if (input.hasClass("is-invalid")) {
            smAdmin.showFieldError(input, smAdmin.validateField(input));
        }
        if (input.is("[data-sm-group=payment]")) {
            smAdmin.validatePaymentMethods();
        }
        if (input.is('[data-sm-field^="sections."]')) {
            smAdmin.refreshHomePageOptions();
        }
        smAdmin.refreshSettingsUi();
        smAdmin.refreshTabErrors();
    });
    form.on("focusout", "[data-sm-field]", function () {
        var input = $(this);
        if ($.trim(input.val()) !== "" || input.hasClass("is-invalid")) {
            smAdmin.showFieldError(input, smAdmin.validateField(input));
            smAdmin.refreshTabErrors();
        }
    });
    form.on("keydown", "input", function (event) {
        if (event.key === "Enter") {
            event.preventDefault();
            smAdmin.saveSettings();
        }
    });
    $(document).on("keydown", function (event) {
        if ((event.metaKey || event.ctrlKey) && event.key && event.key.toLowerCase() === "s") {
            event.preventDefault();
            smAdmin.saveSettings();
        }
    });
    $("#smPrimaryColorPicker").on("input change", function () {
        $("#smPrimaryColor").val(this.value).trigger("input");
    });
    $("#smPrimaryColor").on("input", function () {
        var value = $.trim(this.value);
        if (smAdmin.isHexColor(value)) {
            $("#smPrimaryColorPicker").val(value.toLowerCase());
        }
    });
    $(".sm-color-swatch").on("click", function () {
        var input = $("#smPrimaryColor");
        input.val($(this).attr("data-sm-color")).trigger("input");
        smAdmin.showFieldError(input, null);
        smAdmin.refreshTabErrors();
    });
    $("#smGameMoveSpeedRange").on("input change", function () {
        $("#smGameMoveSpeed").val(this.value).trigger("input");
    });
    $("#smGameMoveSpeed").on("input", function () {
        var value = Number(this.value);
        if (this.value !== "" && isFinite(value)) {
            $("#smGameMoveSpeedRange").val(value);
        }
    });
    $("#smSaveButton").on("click", function () {
        smAdmin.saveSettings();
    });
    $("#smResetConfirmButton").on("click", function () {
        smAdmin.resetSettings();
    });
    $('#smSettingsTabs a[data-toggle="tab"]').on("shown.bs.tab", function (event) {
        var tab = $(event.target).attr("data-sm-tab");
        if (location.hash === "#" + tab) {
            return;
        }
        try {
            history.replaceState(null, "", location.pathname + location.search + "#" + tab);
        } catch (e) {
            location.hash = tab;
        }
    });
};

smAdmin.restoreSettingsTab = function () {
    var tab = location.hash.replace("#", "");
    if (smAdmin.SETTINGS_TABS.indexOf(tab) >= 0) {
        $('#smSettingsTabs [data-sm-tab="' + tab + '"]').tab("show");
    }
};

smAdmin.validateField = function (input) {
    if (input.is(":checkbox")) {
        return null;
    }
    var raw = $.trim(input.val());
    if (!raw) {
        return input.prop("required") ? smAdmin.msg("error_required") : null;
    }
    var maxLength = Number(input.attr("maxlength"));
    if (maxLength && raw.length > maxLength) {
        return smAdmin.msg("error_max_length", maxLength);
    }
    if (input.attr("type") === "number") {
        var number = Number(raw);
        var min = Number(input.attr("min"));
        var max = Number(input.attr("max"));
        var decimals = Number(input.attr("data-sm-decimals") || 0);
        if (!isFinite(number)) {
            return smAdmin.msg("error_invalid_number");
        }
        if (!decimals && Math.floor(number) !== number) {
            return smAdmin.msg("error_whole_number");
        }
        if (decimals && Math.abs(Math.round(number * Math.pow(10, decimals)) - number * Math.pow(10, decimals)) > 1e-6) {
            return smAdmin.msg("error_max_decimals", decimals);
        }
        if (number < min || number > max) {
            return smAdmin.msg("error_range", smAdmin.formatNumber(min), smAdmin.formatNumber(max));
        }
    }
    var pattern = input.attr("data-sm-pattern");
    if (pattern === "hex" && !smAdmin.isHexColor(raw)) {
        return smAdmin.msg("error_hex_color");
    }
    if (pattern === "ws" && !/^wss?:\/\/[^\s/]+/i.test(raw)) {
        return smAdmin.msg("error_websocket_url");
    }
    return null;
};

smAdmin.showFieldError = function (input, message) {
    input.toggleClass("is-invalid", !!message);
    $("#" + input.attr("id") + "Error")
        .text(message || "")
        .toggleClass("d-block", !!message);
};

smAdmin.showPaymentMethodsError = function (visible) {
    $('[data-sm-error-for="' + smAdmin.PAYMENT_METHODS_ERROR_KEY + '"]')
        .text(visible ? smAdmin.msg("error_payment_method_required") : "")
        .toggleClass("d-block", visible);
};

smAdmin.validatePaymentMethods = function () {
    var valid = $("[data-sm-group=payment]:checked").length > 0;
    smAdmin.showPaymentMethodsError(!valid);
    return valid;
};

smAdmin.clearValidation = function () {
    $("#smSettingsForm .is-invalid").removeClass("is-invalid");
    $("#smSettingsForm .invalid-feedback").text("").removeClass("d-block");
    smAdmin.refreshTabErrors();
};

smAdmin.refreshTabErrors = function () {
    $("#smSettingsTabs [data-sm-tab]").each(function () {
        var link = $(this);
        var pane = $(link.attr("href"));
        var hasError = pane.find(".is-invalid, .invalid-feedback.d-block").length > 0;
        link.find(".sm-tab-error-dot").remove();
        link.toggleClass("text-danger", hasError);
        if (hasError) {
            link.append($("<span>")
                .addClass("sm-tab-error-dot")
                .attr("aria-label", smAdmin.msg("has_errors")));
        }
    });
};

smAdmin.validateSettings = function () {
    var firstInvalid = null;
    $("[data-sm-field]").each(function () {
        var input = $(this);
        var message = smAdmin.validateField(input);
        smAdmin.showFieldError(input, message);
        if (message && !firstInvalid) {
            firstInvalid = input;
        }
    });
    if (!smAdmin.validatePaymentMethods() && !firstInvalid) {
        firstInvalid = $("[data-sm-group=payment]").first();
    }
    smAdmin.refreshTabErrors();
    return firstInvalid;
};

smAdmin.focusField = function (input) {
    var pane = input.closest(".tab-pane");
    var link = $('#smSettingsTabs a[href="#' + pane.attr("id") + '"]');
    if (pane.hasClass("active")) {
        input.trigger("focus");
        return;
    }
    link.one("shown.bs.tab", function () {
        input.trigger("focus");
    });
    link.tab("show");
};

smAdmin.collectSettings = function () {
    var values = {};
    $("[data-sm-field]").each(function () {
        var input = $(this);
        var value;
        if (input.is(":checkbox")) {
            value = input.prop("checked");
        } else if (input.attr("type") === "number") {
            value = Number(input.val());
        } else {
            value = $.trim(input.val());
        }
        smAdmin.setPath(values, input.attr("data-sm-field"), value);
    });
    values.primaryColor = values.primaryColor.toLowerCase();
    return values;
};

smAdmin.getServerErrorMessage = function (input, code) {
    var message = smAdmin.validateField(input);
    if (message) {
        return message;
    }
    if (code === "required") {
        return smAdmin.msg("error_required");
    }
    if (code === "tooLong" && input.attr("maxlength")) {
        return smAdmin.msg("error_max_length", input.attr("maxlength"));
    }
    return smAdmin.msg("error_invalid");
};

smAdmin.showServerErrors = function (errors) {
    var firstInvalid = null;
    Object.keys(errors || {}).forEach(function (field) {
        if (field === smAdmin.PAYMENT_METHODS_ERROR_KEY) {
            smAdmin.showPaymentMethodsError(true);
            firstInvalid = firstInvalid || $("[data-sm-group=payment]").first();
            return;
        }
        var input = $('[data-sm-field="' + field + '"]');
        if (!input.length) {
            return;
        }
        smAdmin.showFieldError(input, smAdmin.getServerErrorMessage(input, errors[field]));
        firstInvalid = firstInvalid || input;
    });
    smAdmin.refreshTabErrors();
    return firstInvalid;
};

smAdmin.processSaveError = function (response) {
    if (response && response.status === 400 && response.responseJSON) {
        var firstInvalid = smAdmin.showServerErrors(response.responseJSON);
        if (firstInvalid) {
            smAdmin.focusField(firstInvalid);
        }
        smAdmin.toast("error", smAdmin.msg("not_saved_title"), smAdmin.msg("not_saved_body"));
        return;
    }
    ezyadmin.processUpdateApiErrors({}, response);
    if (response && response.status !== 401) {
        smAdmin.toast("error", smAdmin.msg("not_saved_title"), smAdmin.msg("save_failed_body"));
    }
};

smAdmin.updateLastSaved = function () {
    var now = new Date();
    var time = smAdmin.pad(now.getHours()) + ":" + smAdmin.pad(now.getMinutes()) + ":" + smAdmin.pad(now.getSeconds());
    $("#smLastSaved").text(smAdmin.msg("last_saved_at", time));
};

smAdmin.putSettings = function (settings, onSuccess) {
    smAdmin.setSaving(true);
    $.ajax({
        type: "PUT",
        url: smAdmin.SETTINGS_API_URL,
        contentType: "application/json",
        data: JSON.stringify(settings),
        success: function () {
            onSuccess();
        },
        error: function (response) {
            smAdmin.processSaveError(response);
        },
        complete: function () {
            smAdmin.setSaving(false);
        }
    });
};

smAdmin.saveSettings = function () {
    if (smAdmin.saving) {
        return false;
    }
    var firstInvalid = smAdmin.validateSettings();
    if (firstInvalid) {
        smAdmin.focusField(firstInvalid);
        smAdmin.toast("error", smAdmin.msg("not_saved_title"), smAdmin.msg("not_saved_body"));
        return false;
    }
    var settings = smAdmin.mergeDeep(smAdmin.mergeDeep({}, smAdmin.settings), smAdmin.collectSettings());
    smAdmin.putSettings(settings, function () {
        smAdmin.settings = settings;
        smAdmin.setDirty(false);
        smAdmin.updateLastSaved();
        smAdmin.toast("success", smAdmin.msg("saved_title"), smAdmin.msg("saved_body"));
    });
    return true;
};

smAdmin.resetSettings = function () {
    if (smAdmin.saving) {
        return;
    }
    var defaults = smAdmin.cloneDefaults();
    $("#smResetModal").modal("hide");
    smAdmin.putSettings(defaults, function () {
        smAdmin.settings = defaults;
        smAdmin.fillSettingsForm(defaults);
        smAdmin.updateLastSaved();
        smAdmin.toast("success", smAdmin.msg("reset_title"), smAdmin.msg("reset_body"));
    });
};
