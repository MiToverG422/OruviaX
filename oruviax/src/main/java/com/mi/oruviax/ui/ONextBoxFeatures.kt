package com.mi.oruviax.ui

import androidx.annotation.StringRes
import com.mi.oruviax.R

/**
 * ONextBox ee2d691, FeaturesScreen.colorOs17FeatureMainEntries, in launcher order.
 * Packages are icon sources only.
 */
internal enum class ONextBoxFeature(@StringRes val title: Int, vararg val packages: String) {
    Desktop(
        R.string.onextbox_section_system_desktop,
        "com.android.launcher",
        "com.oplus.launcher",
        "com.coloros.launcher",
    ),
    SystemUi(R.string.onextbox_section_lsp, "com.android.systemui"),
    Settings(R.string.onextbox_tab_settings, "com.android.settings"),
    SecurityPermission(R.string.onextbox_feature_permission_manager_title, "com.oplus.securitypermission"),
    PhoneManager(R.string.onextbox_phone_manager_title, "com.coloros.phonemanager"),
    SecurePay(R.string.onextbox_secure_pay_title, "com.coloros.securepay"),
    GameAssistant(R.string.onextbox_game_assistant_title, "com.oplus.games"),
    ThemeStore(R.string.onextbox_theme_store_title, "com.heytap.themestore", "com.oplus.themestore"),
    Camera(R.string.onextbox_camera_page_title, "com.oplus.camera"),
    Gallery(R.string.onextbox_gallery_page_title, "com.coloros.gallery3d"),
    MultiApp(R.string.onextbox_multiapp_page_title, "com.oplus.multiapp"),
    OShare(R.string.onextbox_oshare_title, "com.coloros.oshare"),
    SoftwareUpdate(R.string.onextbox_ota_page_title, "com.oplus.ota"),
    FileManager(R.string.onextbox_feature_file_manager_title, "com.coloros.filemanager"),
    Battery(R.string.onextbox_battery_page_title, "com.oplus.battery"),
    TrafficManagement(R.string.onextbox_traffic_page_title, "com.oplus.trafficmonitor"),
    Keyboard(R.string.onextbox_keyboard_page_title, "com.oplus.keyboard"),
    Browser(R.string.onextbox_browser_page_title, "com.heytap.browser"),
    Weather(R.string.onextbox_weather_page_title, "com.coloros.weather2"),
    PhotoPicker(
        R.string.onextbox_photopicker_page_title,
        "com.android.photopicker",
        "com.google.android.photopicker",
    ),
    EngineerMode(R.string.onextbox_engineer_page_title, "com.oplus.engineermode"),
    Pictorial(R.string.onextbox_pictorial_page_title, "com.heytap.pictorial"),
    Wallpapers(R.string.onextbox_feature_wallpapers_title, "com.oplus.wallpapers"),
    MobileNetwork(R.string.onextbox_feature_mobile_network_title, "com.android.phone"),
    Aod(R.string.onextbox_feature_aod_enhance_title, "com.oplus.aod"),
    Screenshot(R.string.onextbox_feature_screenshot_title, "com.oplus.screenshot", "com.coloros.screenshot"),
    ScreenRecording(
        R.string.onextbox_feature_screen_recording_title,
        "com.oplus.screenrecorder",
        "com.coloros.screenrecorder",
    ),
    Assistant(
        R.string.onextbox_feature_assistant_title,
        "com.heytap.speechassist",
        "com.coloros.speechassist",
        "com.oplus.speechassist",
        "com.google.android.googlequicksearchbox",
    ),
    Translation(R.string.onextbox_feature_translation_title, "com.coloros.translate"),
    SmartSidebar(R.string.onextbox_sidebar_page_title, "com.coloros.smartsidebar"),
    AppInstaller(R.string.onextbox_installer_cleanup_title, "com.oplus.appdetail", "com.oplus.stdsp"),
    PackageInstaller(
        R.string.onextbox_package_installer_title,
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    ),
    AndroidSystem(R.string.onextbox_feature_android_system_title, "android"),
    Esim(R.string.onextbox_feature_esim_title, "com.oplus.euicc", "com.google.android.euicc"),
    AppMarket(R.string.onextbox_feature_app_market_title, "com.heytap.market"),
    Wallet(R.string.onextbox_feature_wallet_title, "com.finshell.wallet"),
    QuickAppServices(R.string.onextbox_feature_quick_app_services_title, "com.nearme.instant.platform"),
    Athena(R.string.onextbox_feature_group_athena, "com.oplus.athena"),
}
