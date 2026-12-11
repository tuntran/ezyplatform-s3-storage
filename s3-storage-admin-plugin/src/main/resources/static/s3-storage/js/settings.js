var s3Storage = {
    apiUrl: '/s3-storage/api/v1',
    migrationPollMillis: 2000,
    migrationPollTimer: null,
    migrationRunning: false,
    settings: {},
    messages: {},
    publicReadStatusTexts: {},
    migrationStateTexts: {},
    reasonTexts: {},
    errorCodeTexts: {}
};

s3Storage.init = function() {
    Object.assign(ezyadmin.errorMessageByCode, s3Storage.errorCodeTexts);
    $('#s3Enabled').on('change', s3Storage.onEnabledChange);
    s3Storage.renderSettings(s3Storage.settings);
    s3Storage.checkPublicRead();
    s3Storage.loadPending();
    s3Storage.loadMigrationProgress();
};

s3Storage.request = function(method, path, data) {
    var options = {
        type: method,
        url: s3Storage.apiUrl + path,
        dataType: 'json'
    };
    if (data !== undefined) {
        options.data = JSON.stringify(data);
        options.contentType = 'application/json';
    }
    return $.ajax(options);
};

s3Storage.errorDataOf = function(xhr) {
    return xhr && xhr.status === 400 && xhr.responseJSON ? xhr.responseJSON : null;
};

s3Storage.handleRequestError = function(xhr, title) {
    ezyadmin.processGetApiErrors(xhr);
    if (xhr && xhr.status !== 401) {
        ezyadmin.shortToast('bg-danger', title, s3Storage.messages.requestFailed);
    }
};

s3Storage.reasonText = function(reason, detail) {
    var text = s3Storage.reasonTexts[reason] || s3Storage.reasonTexts.failed;
    return detail ? text + ' (' + detail + ')' : text;
};

s3Storage.failureText = function(data) {
    if (data.settings === 'incomplete') {
        return s3Storage.reasonTexts.settingsIncomplete;
    }
    return s3Storage.reasonText(data.reason, data.detail);
};

s3Storage.setButtonBusy = function(buttonId, busy) {
    $('#' + buttonId).prop('disabled', busy);
};

s3Storage.renderSettings = function(settings) {
    s3Storage.settings = settings;
    $('#s3Enabled').prop('checked', settings.active);
    $('#s3ActiveText').toggleClass('d-none', !settings.active);
    $('#s3InactiveText').toggleClass('d-none', settings.active);
    $('#s3IncompleteText').toggleClass('d-none', settings.complete);
    $('#s3MigrationEnableFirst').toggleClass('d-none', settings.active);
    $('#s3SecretKeySetBadge').toggleClass('d-none', !settings.secretKeySet);
    $('#s3SecretKeyNotSetBadge').toggleClass('d-none', settings.secretKeySet);
    $('#s3SecretKey').attr(
        'placeholder',
        settings.secretKeySet ? s3Storage.messages.secretKeyKeepPlaceholder : ''
    );
    var prefix = settings.prefix ? settings.prefix + '/' : '';
    $('#s3PublicPrefix').text(settings.bucket + '/' + prefix + 'public/');
};

s3Storage.renderFormValues = function(settings) {
    $('#s3Endpoint').val(settings.endpoint);
    $('#s3Region').val(settings.region);
    $('#s3Bucket').val(settings.bucket);
    $('#s3AccessKey').val(settings.accessKey);
    $('#s3SecretKey').val('');
    $('#s3PathStyle').prop('checked', settings.pathStyle);
    $('#s3Prefix').val(settings.prefix);
    $('#s3PresignExpirySeconds').val(settings.presignExpirySeconds);
    $('#s3PublicBaseUrl').val(settings.publicBaseUrl);
};

s3Storage.collectFormData = function() {
    var formData = ezyadmin.formDataToObject('s3StorageSettingsForm');
    formData.pathStyle = $('#s3PathStyle').prop('checked');
    return formData;
};

s3Storage.showStatusMessage = function(text) {
    $('#s3StatusMessage').text(text || '').toggleClass('d-none', !text);
};

s3Storage.saveSettings = function() {
    var formData = s3Storage.collectFormData();
    s3Storage.setButtonBusy('s3SaveButton', true);
    s3Storage.request('PUT', '/settings', formData)
        .done(function(settings) {
            ezyadmin.hideFormErrors(formData);
            s3Storage.renderSettings(settings);
            s3Storage.renderFormValues(settings);
            ezyadmin.shortToast('bg-success', s3Storage.messages.saved);
            s3Storage.checkPublicRead();
        })
        .fail(function(xhr) {
            var data = s3Storage.errorDataOf(xhr);
            if (data && data.reason) {
                var text = s3Storage.failureText(data);
                s3Storage.showStatusMessage(s3Storage.messages.saveFailed + ': ' + text);
                ezyadmin.shortToast('bg-danger', s3Storage.messages.saveFailed, text);
                return;
            }
            ezyadmin.shortToast('bg-danger', s3Storage.messages.saveFailed);
            ezyadmin.processUpdateApiErrors(formData, xhr);
        })
        .always(function() {
            s3Storage.setButtonBusy('s3SaveButton', false);
        });
};

s3Storage.showTestResult = function(success, text) {
    $('#s3TestResult')
        .text(text)
        .removeClass('d-none text-success text-danger text-muted')
        .addClass(success === null ? 'text-muted' : (success ? 'text-success' : 'text-danger'));
};

s3Storage.testConnection = function() {
    var formData = s3Storage.collectFormData();
    s3Storage.setButtonBusy('s3TestConnectionButton', true);
    s3Storage.showTestResult(null, s3Storage.messages.connectionTesting);
    s3Storage.request('POST', '/settings/test-connection', formData)
        .done(function(result) {
            ezyadmin.hideFormErrors(formData);
            if (result.success) {
                s3Storage.showTestResult(true, s3Storage.messages.connectionOk);
                ezyadmin.shortToast('bg-success', s3Storage.messages.connectionOk);
            } else {
                var reason = s3Storage.reasonText(result.reason, result.detail);
                s3Storage.showTestResult(false, s3Storage.messages.connectionFailed + ': ' + reason);
                ezyadmin.shortToast('bg-danger', s3Storage.messages.connectionFailed, reason);
            }
        })
        .fail(function(xhr) {
            s3Storage.showTestResult(false, s3Storage.messages.connectionFailed);
            ezyadmin.processUpdateApiErrors(formData, xhr);
        })
        .always(function() {
            s3Storage.setButtonBusy('s3TestConnectionButton', false);
        });
};

s3Storage.renderPublicRead = function(result) {
    var badgeClasses = {
        READABLE: 'badge-success',
        PRIVATE_EXPOSED: 'badge-danger',
        NOT_READABLE: 'badge-danger',
        UNKNOWN: 'badge-secondary'
    };
    $('#s3PublicReadStatus')
        .text(s3Storage.publicReadStatusTexts[result.status] || result.status)
        .removeClass('badge-success badge-danger badge-secondary badge-info')
        .addClass(badgeClasses[result.status] || 'badge-secondary');
    $('#s3PublicReadReason').text(
        result.reason ? s3Storage.reasonText(result.reason, result.detail) : ''
    );
    $('#s3PrivateExposedWarning').toggleClass('d-none', result.status !== 'PRIVATE_EXPOSED');
    if (result.publicPrefix) {
        $('#s3PublicPrefix').text(result.publicPrefix);
    }
};

s3Storage.setPublicReadBusy = function(busy) {
    s3Storage.setButtonBusy('s3PublicReadCheckButton', busy);
    s3Storage.setButtonBusy('s3MakePublicButton', busy);
    if (busy) {
        $('#s3PublicReadStatus')
            .text(s3Storage.messages.publicReadChecking)
            .removeClass('badge-success badge-danger badge-secondary')
            .addClass('badge-info');
        $('#s3PublicReadReason').text('');
    }
};

s3Storage.checkPublicRead = function() {
    s3Storage.setPublicReadBusy(true);
    s3Storage.request('GET', '/settings/public-read')
        .done(s3Storage.renderPublicRead)
        .fail(function(xhr) {
            s3Storage.renderPublicRead({ status: 'UNKNOWN', reason: 'failed' });
            s3Storage.handleRequestError(xhr, s3Storage.publicReadStatusTexts.UNKNOWN);
        })
        .always(function() {
            s3Storage.setPublicReadBusy(false);
        });
};

s3Storage.pendingText = function(value, capped) {
    return capped ? s3Storage.messages.pendingCapped.split('%count%').join(value) : value;
};

s3Storage.renderPending = function(result) {
    $('#s3PendingMedia').text(s3Storage.pendingText(result.pendingMedia, result.mediaCapped));
    $('#s3PendingObjects').text(s3Storage.pendingText(result.pendingObjects, result.objectsCapped));
    $('#s3PendingFailing').text(result.failing);
};

s3Storage.loadPending = function() {
    s3Storage.setButtonBusy('s3PendingRefreshButton', true);
    s3Storage.request('GET', '/settings/pending')
        .done(s3Storage.renderPending)
        .fail(function(xhr) {
            s3Storage.handleRequestError(xhr, s3Storage.messages.pendingLoadFailed);
        })
        .always(function() {
            s3Storage.setButtonBusy('s3PendingRefreshButton', false);
        });
};

s3Storage.onMakePublicButton = function() {
    var prefix = $('#s3PublicPrefix').text();
    var bucket = s3Storage.settings.bucket || '';
    $('#s3-storage-make-public-modal-body-content').text(
        s3Storage.messages.publicReadConfirm
            .split('%bucket%').join(bucket)
            .split('%prefix%').join(prefix)
    );
    $('#s3-storage-make-public-modal').modal('show');
};

s3Storage.makePublicReadable = function() {
    s3Storage.setPublicReadBusy(true);
    s3Storage.request('POST', '/settings/public-read')
        .done(function(result) {
            s3Storage.renderPublicRead(result);
            ezyadmin.shortToast('bg-success', s3Storage.messages.publicReadMade);
        })
        .fail(function(xhr) {
            var data = s3Storage.errorDataOf(xhr);
            if (data) {
                ezyadmin.shortToast(
                    'bg-danger',
                    s3Storage.messages.publicReadMakeFailed,
                    s3Storage.failureText(data)
                );
                s3Storage.checkPublicRead();
            } else {
                s3Storage.renderPublicRead({ status: 'UNKNOWN', reason: 'failed' });
                s3Storage.handleRequestError(xhr, s3Storage.messages.publicReadMakeFailed);
            }
        })
        .always(function() {
            s3Storage.setPublicReadBusy(false);
        });
};

s3Storage.onEnabledChange = function() {
    var enable = $('#s3Enabled').prop('checked');
    var failedTitle = enable ? s3Storage.messages.enableFailed : s3Storage.messages.disableFailed;
    $('#s3Enabled').prop('disabled', true);
    s3Storage.showStatusMessage('');
    s3Storage.request('POST', enable ? '/settings/enable' : '/settings/disable')
        .done(function(settings) {
            s3Storage.renderSettings(settings);
            ezyadmin.shortToast(
                'bg-success',
                settings.active ? s3Storage.messages.enabled : s3Storage.messages.disabled
            );
        })
        .fail(function(xhr) {
            $('#s3Enabled').prop('checked', !enable);
            var data = s3Storage.errorDataOf(xhr);
            if (data) {
                var text = s3Storage.failureText(data);
                s3Storage.showStatusMessage(failedTitle + ': ' + text);
                ezyadmin.shortToast('bg-danger', failedTitle, text);
            } else {
                s3Storage.handleRequestError(xhr, failedTitle);
            }
        })
        .always(function() {
            $('#s3Enabled').prop('disabled', false);
        });
};

s3Storage.formatCount = function(value) {
    return ezyadmin.formatNumberWithCommas(String(value || 0));
};

s3Storage.renderMigration = function(progress) {
    var stateClasses = {
        RUNNING: 'badge-primary',
        COMPLETED: 'badge-success',
        FAILED: 'badge-danger',
        STOPPED: 'badge-warning'
    };
    s3Storage.migrationRunning = progress.running;
    $('#s3MigrationState')
        .text(s3Storage.migrationStateTexts[progress.state] || progress.state)
        .removeClass('badge-primary badge-success badge-danger badge-warning badge-secondary')
        .addClass(stateClasses[progress.state] || 'badge-secondary');
    var processedText = s3Storage.formatCount(progress.processed)
        + ' / ' + s3Storage.formatCount(progress.total);
    $('#s3MigrationProcessed').text(processedText);
    $('#s3MigrationMigrated').text(s3Storage.formatCount(progress.migrated));
    $('#s3MigrationSkipped').text(s3Storage.formatCount(progress.skipped));
    $('#s3MigrationMissing').text(s3Storage.formatCount(progress.missing));
    $('#s3MigrationFailed').text(s3Storage.formatCount(progress.failed));
    $('#s3MigrationStartedAt').text(ezyadmin.formatTimeStamp(progress.startedAt));
    $('#s3MigrationFinishedAt').text(ezyadmin.formatTimeStamp(progress.finishedAt));
    var percent = progress.total > 0
        ? Math.min(100, Math.floor(progress.processed * 100 / progress.total))
        : (progress.state === 'COMPLETED' ? 100 : 0);
    $('#s3MigrationProgressBar')
        .css('width', percent + '%')
        .attr('aria-valuenow', percent)
        .text(percent > 0 ? percent + '%' : '')
        .toggleClass('progress-bar-striped progress-bar-animated', progress.running);
    $('#s3MigrationInterrupted').toggleClass('d-none', !progress.interrupted);
    $('#s3MigrationStartButton').prop('disabled', progress.running);
    $('#s3MigrationStopButton').toggleClass('d-none', !progress.running);
    var errors = progress.recentErrors || [];
    var $errors = $('#s3MigrationErrors').empty();
    errors.forEach(function(error) {
        $errors.append($('<li></li>').text(error));
    });
    $('#s3MigrationErrorsWrapper').toggleClass('d-none', errors.length === 0);
    s3Storage.scheduleMigrationPoll();
};

s3Storage.scheduleMigrationPoll = function() {
    if (s3Storage.migrationPollTimer) {
        clearTimeout(s3Storage.migrationPollTimer);
        s3Storage.migrationPollTimer = null;
    }
    if (s3Storage.migrationRunning) {
        s3Storage.migrationPollTimer = setTimeout(
            s3Storage.loadMigrationProgress,
            s3Storage.migrationPollMillis
        );
    }
};

s3Storage.loadMigrationProgress = function() {
    s3Storage.request('GET', '/migration/progress')
        .done(s3Storage.renderMigration)
        .fail(function(xhr) {
            s3Storage.handleRequestError(xhr, s3Storage.migrationStateTexts.FAILED);
            s3Storage.scheduleMigrationPoll();
        });
};

s3Storage.onMigrationStartButton = function() {
    var text = s3Storage.messages.migrationConfirm;
    if (!s3Storage.settings.active) {
        text = text + ' ' + s3Storage.messages.migrationConfirmInactive;
    }
    $('#s3-storage-migration-modal-body-content').text(text);
    $('#s3-storage-migration-modal').modal('show');
};

s3Storage.migrationFailureText = function(data) {
    if (data.migration === 'running') {
        return s3Storage.messages.migrationAlreadyRunning;
    }
    if (data.migration === 'notRunning') {
        return s3Storage.messages.migrationNotRunning;
    }
    if (data.connection === 'failed') {
        return s3Storage.messages.connectionFailed;
    }
    return s3Storage.failureText(data);
};

s3Storage.startMigration = function() {
    s3Storage.setButtonBusy('s3MigrationStartButton', true);
    s3Storage.request('POST', '/migration/start')
        .done(function(progress) {
            ezyadmin.shortToast('bg-success', s3Storage.messages.migrationStarted);
            s3Storage.renderMigration(progress);
        })
        .fail(function(xhr) {
            s3Storage.setButtonBusy('s3MigrationStartButton', false);
            var data = s3Storage.errorDataOf(xhr);
            if (data) {
                ezyadmin.shortToast(
                    'bg-danger',
                    s3Storage.messages.migrationStartFailed,
                    s3Storage.migrationFailureText(data)
                );
                s3Storage.loadMigrationProgress();
            } else {
                s3Storage.handleRequestError(xhr, s3Storage.messages.migrationStartFailed);
            }
        });
};

s3Storage.stopMigration = function() {
    s3Storage.setButtonBusy('s3MigrationStopButton', true);
    s3Storage.request('POST', '/migration/stop')
        .done(function(progress) {
            ezyadmin.shortToast('bg-info', s3Storage.messages.migrationStopRequested);
            s3Storage.renderMigration(progress);
        })
        .fail(function(xhr) {
            var data = s3Storage.errorDataOf(xhr);
            if (data) {
                ezyadmin.shortToast('bg-warning', s3Storage.migrationFailureText(data));
                s3Storage.loadMigrationProgress();
            } else {
                s3Storage.handleRequestError(xhr, s3Storage.migrationStateTexts.STOPPED);
            }
        })
        .always(function() {
            s3Storage.setButtonBusy('s3MigrationStopButton', false);
        });
};

s3Storage.onPromptConfirmed = function(modalId) {
    $('#' + modalId).modal('hide');
    if (modalId === 's3-storage-make-public-modal') {
        s3Storage.makePublicReadable();
    } else if (modalId === 's3-storage-migration-modal') {
        s3Storage.startMigration();
    }
};
