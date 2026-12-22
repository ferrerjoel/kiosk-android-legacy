package com.kiosk.panel;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {

    private KioskConfig config;
    private EditText urlInput;
    private EditText refreshInput;
    private CheckBox dailyRefreshCheckbox;
    private TextView brightnessLabel;
    private SeekBar brightnessSeek;
    private EditText offTimeInput;
    private EditText onTimeInput;
    private RadioGroup orientationGroup;
    private EditText bootDelayInput;
    private CheckBox homeModeCheckbox;
    private CheckBox serverEnabledCheckbox;
    private EditText portInput;
    private EditText tokenInput;
    private TextView adminStatusText;
    private Button adminButton;
    private TextView pinSectionTitle;
    private TextView pinDefaultWarning;
    private EditText pinCurrentInput;
    private EditText pinNewInput;
    private EditText pinConfirmInput;
    private Button saveButton;
    private Button reloadButton;
    private Button testButton;
    private Button exitButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        config = new KioskConfig(this);
        setRequestedOrientation(config.getActivityOrientation());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_settings);
        bindViews();
        populate();
        brightnessSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updateBrightnessLabel(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (validateAndSave()) {
                    Toast.makeText(SettingsActivity.this, R.string.toast_saved, Toast.LENGTH_SHORT).show();
                    finish();
                }
            }
        });
        reloadButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (validateAndSave()) {
                    KioskIntents.send(SettingsActivity.this, KioskIntents.ACTION_RELOAD);
                    finish();
                }
            }
        });
        testButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (validateAndSave()) {
                    KioskIntents.sendLoadUrl(SettingsActivity.this, urlInput.getText().toString().trim());
                    finish();
                }
            }
        });
        adminButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestDeviceAdmin();
            }
        });
        exitButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmExit();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        KioskRuntime.endSettingsExternalFlow();
        KioskRuntime.setSettingsResumed(true);
        updateAdminStatus();
    }

    @Override
    protected void onPause() {
        KioskRuntime.setSettingsResumed(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        KioskRuntime.endSettingsExternalFlow();
        KioskRuntime.setSettingsResumed(false);
        super.onDestroy();
    }

    private void bindViews() {
        urlInput = (EditText) findViewById(R.id.url_input);
        refreshInput = (EditText) findViewById(R.id.refresh_input);
        dailyRefreshCheckbox = (CheckBox) findViewById(R.id.daily_refresh_checkbox);
        brightnessLabel = (TextView) findViewById(R.id.brightness_label);
        brightnessSeek = (SeekBar) findViewById(R.id.brightness_seek);
        offTimeInput = (EditText) findViewById(R.id.off_time_input);
        onTimeInput = (EditText) findViewById(R.id.on_time_input);
        orientationGroup = (RadioGroup) findViewById(R.id.orientation_group);
        bootDelayInput = (EditText) findViewById(R.id.boot_delay_input);
        homeModeCheckbox = (CheckBox) findViewById(R.id.home_mode_checkbox);
        serverEnabledCheckbox = (CheckBox) findViewById(R.id.server_enabled_checkbox);
        portInput = (EditText) findViewById(R.id.port_input);
        tokenInput = (EditText) findViewById(R.id.token_input);
        adminStatusText = (TextView) findViewById(R.id.admin_status_text);
        adminButton = (Button) findViewById(R.id.admin_button);
        pinSectionTitle = (TextView) findViewById(R.id.pin_section_title);
        pinDefaultWarning = (TextView) findViewById(R.id.pin_default_warning);
        pinCurrentInput = (EditText) findViewById(R.id.pin_current_input);
        pinNewInput = (EditText) findViewById(R.id.pin_new_input);
        pinConfirmInput = (EditText) findViewById(R.id.pin_confirm_input);
        saveButton = (Button) findViewById(R.id.save_button);
        reloadButton = (Button) findViewById(R.id.reload_button);
        testButton = (Button) findViewById(R.id.test_button);
        exitButton = (Button) findViewById(R.id.exit_button);
    }

    private void populate() {
        urlInput.setText(config.getUrl());
        refreshInput.setText(String.valueOf(config.getRefreshSeconds()));
        dailyRefreshCheckbox.setChecked(config.isDailyRefresh());
        brightnessSeek.setProgress(config.getBrightness());
        updateBrightnessLabel(config.getBrightness());
        offTimeInput.setText(config.getOffTime());
        onTimeInput.setText(config.getOnTime());
        orientationGroup.check(orientationRadioId(config.getOrientation()));
        bootDelayInput.setText(String.valueOf(config.getBootDelaySeconds()));
        homeModeCheckbox.setChecked(config.getHomeMode());
        serverEnabledCheckbox.setChecked(config.getServerPort() > 0);
        int port = config.getPort();
        portInput.setText(String.valueOf(port > 0 ? port : KioskConfig.DEFAULT_PORT));
        tokenInput.setText(config.getToken());
        updateAdminStatus();
        boolean defaultPinActive = config.isDefaultPinActive();
        pinSectionTitle.setText(defaultPinActive ? R.string.section_pin_required : R.string.section_pin);
        pinDefaultWarning.setVisibility(defaultPinActive ? View.VISIBLE : View.GONE);
    }

    private void confirmExit() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.exit_dialog_title)
                .setMessage(R.string.exit_dialog_message)
                .setPositiveButton(R.string.exit_dialog_confirm, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        exitKiosk();
                    }
                })
                .setNegativeButton(R.string.exit_dialog_cancel, null)
                .show();
    }

    private void exitKiosk() {
        config.setKioskPaused(true);
        if (config.getHomeMode()) {
            config.setHomeMode(false);
            KioskConfig.applyHomeMode(this, false);
        }
        KioskAlarms.cancelAll(this);
        KioskService.stop(this);
        KioskRuntime.setSettingsResumed(false);
        KioskRuntime.endSettingsExternalFlow();
        KioskRuntime.setMainActivityResumed(false);
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        Intent chooser = Intent.createChooser(home, getString(R.string.exit_chooser_title));
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(chooser);
        finishAffinity();
    }

    private void updateAdminStatus() {
        if (adminStatusText == null || adminButton == null) {
            return;
        }
        boolean active = KioskScreen.isDeviceAdminActive(this);
        adminStatusText.setText(active ? R.string.admin_status_active : R.string.admin_status_inactive);
        adminButton.setText(active ? R.string.admin_button_active : R.string.admin_button_activate);
        adminButton.setEnabled(!active);
    }

    private void requestDeviceAdmin() {
        DevicePolicyManager manager = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (manager == null) {
            return;
        }
        ComponentName admin = KioskScreen.deviceAdminComponent(this);
        if (manager.isAdminActive(admin)) {
            updateAdminStatus();
            return;
        }
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_explanation));
        KioskRuntime.beginSettingsExternalFlow(120000L);
        startActivity(intent);
    }

    private boolean validateAndSave() {
        String url = urlInput.getText().toString().trim();
        if (!KioskConfig.isValidUrl(url)) {
            showError(R.string.error_url);
            urlInput.requestFocus();
            return false;
        }
        int refresh = parseInt(refreshInput.getText().toString().trim(), -1);
        if (refresh < 0 || refresh > KioskConfig.MAX_REFRESH_SECONDS) {
            showError(R.string.error_refresh);
            refreshInput.requestFocus();
            return false;
        }
        int offMinutes = KioskConfig.parseMinutes(offTimeInput.getText().toString().trim());
        int onMinutes = KioskConfig.parseMinutes(onTimeInput.getText().toString().trim());
        if (offMinutes < 0 || onMinutes < 0) {
            showError(R.string.error_time);
            return false;
        }
        if (offMinutes == onMinutes) {
            showError(R.string.error_same_time);
            return false;
        }
        int bootDelay = parseInt(bootDelayInput.getText().toString().trim(), -1);
        if (bootDelay < 0 || bootDelay > KioskConfig.MAX_BOOT_DELAY) {
            showError(R.string.error_boot_delay);
            bootDelayInput.requestFocus();
            return false;
        }
        int port = parseInt(portInput.getText().toString().trim(), -1);
        if (port < 1 || port > 65535) {
            showError(R.string.error_port);
            portInput.requestFocus();
            return false;
        }
        boolean defaultPinActive = config.isDefaultPinActive();
        String currentPin = pinCurrentInput.getText().toString().trim();
        String newPin = pinNewInput.getText().toString().trim();
        String confirmPin = pinConfirmInput.getText().toString().trim();
        boolean changePin = currentPin.length() > 0 || newPin.length() > 0 || confirmPin.length() > 0;
        if (changePin) {
            if (newPin.length() == 0 || confirmPin.length() == 0) {
                showError(R.string.error_pin_new_required);
                return false;
            }
            if (KioskConfig.DEFAULT_PIN.equals(newPin)) {
                showError(R.string.error_pin_default_forbidden);
                pinNewInput.requestFocus();
                return false;
            }
            if (!newPin.equals(confirmPin)) {
                showError(R.string.error_pin_match);
                pinConfirmInput.requestFocus();
                return false;
            }
            if (!KioskConfig.isValidPin(newPin)) {
                showError(R.string.error_pin_length);
                pinNewInput.requestFocus();
                return false;
            }
            if (currentPin.length() == 0) {
                showError(R.string.error_pin_current);
                pinCurrentInput.requestFocus();
                return false;
            }
            if (!config.verifyPin(currentPin)) {
                showError(R.string.error_pin_wrong);
                pinCurrentInput.requestFocus();
                return false;
            }
        } else if (defaultPinActive) {
            showError(R.string.error_pin_default_required);
            pinNewInput.requestFocus();
            return false;
        }
        config.setUrl(url);
        config.setRefreshSeconds(refresh);
        config.setDailyRefresh(dailyRefreshCheckbox.isChecked());
        config.setBrightness(brightnessSeek.getProgress());
        config.setOffTime(KioskConfig.formatMinutes(offMinutes));
        config.setOnTime(KioskConfig.formatMinutes(onMinutes));
        config.setOrientation(selectedOrientation());
        config.setBootDelaySeconds(bootDelay);
        config.setHomeMode(homeModeCheckbox.isChecked());
        config.setServerEnabled(serverEnabledCheckbox.isChecked());
        config.setPort(port);
        config.setToken(tokenInput.getText().toString().trim());
        if (changePin) {
            config.setPin(newPin);
        }
        KioskConfig.applyHomeMode(this, homeModeCheckbox.isChecked());
        KioskAlarms.scheduleDaily(this);
        KioskService.send(this, KioskIntents.ACTION_CONFIG_CHANGED);
        KioskIntents.send(this, KioskIntents.ACTION_CONFIG_CHANGED);
        return true;
    }

    private static int orientationRadioId(String orientation) {
        if ("landscape_reverse".equals(orientation)) {
            return R.id.orientation_landscape_reverse;
        }
        if ("landscape_sensor".equals(orientation)) {
            return R.id.orientation_landscape_sensor;
        }
        if ("portrait".equals(orientation)) {
            return R.id.orientation_portrait;
        }
        if ("portrait_reverse".equals(orientation)) {
            return R.id.orientation_portrait_reverse;
        }
        if ("portrait_sensor".equals(orientation)) {
            return R.id.orientation_portrait_sensor;
        }
        if ("sensor".equals(orientation)) {
            return R.id.orientation_sensor;
        }
        return R.id.orientation_landscape;
    }

    private String selectedOrientation() {
        int checked = orientationGroup.getCheckedRadioButtonId();
        if (checked == R.id.orientation_landscape_reverse) {
            return "landscape_reverse";
        }
        if (checked == R.id.orientation_landscape_sensor) {
            return "landscape_sensor";
        }
        if (checked == R.id.orientation_portrait) {
            return "portrait";
        }
        if (checked == R.id.orientation_portrait_reverse) {
            return "portrait_reverse";
        }
        if (checked == R.id.orientation_portrait_sensor) {
            return "portrait_sensor";
        }
        if (checked == R.id.orientation_sensor) {
            return "sensor";
        }
        return "landscape";
    }

    private void updateBrightnessLabel(int value) {
        brightnessLabel.setText(getString(R.string.brightness_value, value));
    }

    private void showError(int messageRes) {
        Toast.makeText(this, messageRes, Toast.LENGTH_LONG).show();
    }

    private static int parseInt(String value, int fallback) {
        if (value == null || value.length() == 0) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
