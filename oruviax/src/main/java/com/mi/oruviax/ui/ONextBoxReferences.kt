// ONextBox ee2d691, SettingsMainPage.AboutReferencesPage. Keep this snapshot
// independent of the libraries and credits used by the current application.
package com.mi.oruviax.ui

import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.mi.oruviax.R

internal enum class ONextBoxAgreement(
    @StringRes val title: Int,
    @StringRes val summary: Int,
    @RawRes val body: Int,
) {
    TermsAndRisk(
        R.string.onextbox_agreement_terms_title, R.string.onextbox_agreement_terms_summary,
        R.raw.onextbox_agreement_terms,
    ),
    Privacy(
        R.string.onextbox_agreement_privacy_title, R.string.onextbox_agreement_privacy_summary,
        R.raw.onextbox_agreement_privacy,
    ),
    PrivilegedAccess(
        R.string.onextbox_agreement_privileged_title, R.string.onextbox_agreement_privileged_summary,
        R.raw.onextbox_agreement_privileged,
    ),
    EsimNetworkSecurity(
        R.string.onextbox_agreement_esim_title, R.string.onextbox_agreement_esim_summary,
        R.raw.onextbox_agreement_esim,
    ),
    OpenSourceLicenses(
        R.string.onextbox_agreement_licenses_title, R.string.onextbox_agreement_licenses_summary,
        R.raw.onextbox_agreement_licenses,
    ),
    DeviceAuthorization(
        R.string.onextbox_agreement_authorization_title, R.string.onextbox_agreement_authorization_summary,
        R.raw.onextbox_agreement_authorization,
    ),
}

internal val onextboxReferences = listOf(
    ReferenceGroup(
        R.string.onextbox_references_ui_section,
        listOf(
            ProjectReference(
                R.string.onextbox_reference_onextbox_coui_title,
                R.string.onextbox_reference_onextbox_coui_summary,
                "https://github.com/MiToverG422/ONextBox",
            ),
            ProjectReference(
                R.string.onextbox_reference_coui_title,
                R.string.onextbox_reference_coui_summary,
                "https://github.com/suqi8/coui",
            ),
            ProjectReference(
                R.string.onextbox_reference_material_icons_title,
                R.string.onextbox_reference_material_icons_summary,
                "https://developer.android.com/reference/kotlin/androidx/compose/material/icons/package-summary",
            ),
            ProjectReference(
                R.string.onextbox_reference_gaze_capsule_title,
                R.string.onextbox_reference_gaze_capsule_summary,
                "https://github.com/Mocha-Realm/gaze",
            ),
            ProjectReference(
                R.string.onextbox_reference_capsule_title,
                R.string.onextbox_reference_capsule_summary,
                "https://github.com/Kyant0/Capsule",
            ),
            ProjectReference(
                R.string.onextbox_reference_liquid_glass_title,
                R.string.onextbox_reference_liquid_glass_summary,
                "https://github.com/Kyant0/AndroidLiquidGlass",
            ),
        ),
    ),
    ReferenceGroup(
        R.string.onextbox_references_feature_section,
        listOf(
            ProjectReference(
                R.string.onextbox_reference_oshin_title,
                R.string.onextbox_reference_oshin_summary,
                "https://github.com/suqi8/OShin",
            ),
            ProjectReference(
                R.string.onextbox_reference_luckytool_title,
                R.string.onextbox_reference_luckytool_summary,
                "https://github.com/luckyzyx/LuckyTool",
            ),
            ProjectReference(
                R.string.onextbox_reference_inxlocker_title,
                R.string.onextbox_reference_inxlocker_summary,
                "https://github.com/Chimioo/InxLocker",
            ),
            ProjectReference(
                R.string.onextbox_reference_corepatch_title,
                R.string.onextbox_reference_corepatch_summary,
                "https://github.com/LSPosed/CorePatch",
            ),
            ProjectReference(
                R.string.onextbox_reference_nrfr_title,
                R.string.onextbox_reference_nrfr_summary,
                "https://github.com/Ackites/Nrfr",
            ),
            ProjectReference(
                R.string.onextbox_reference_browser_purify_title,
                R.string.onextbox_reference_browser_purify_summary,
                "https://github.com/fentia/oppo-browser-purify",
            ),
        ),
    ),
    ReferenceGroup(
        R.string.onextbox_references_library_section,
        listOf(
            ProjectReference(
                R.string.onextbox_reference_dexkit_title,
                R.string.onextbox_reference_dexkit_summary,
                "https://github.com/LuckyPray/DexKit",
            ),
            ProjectReference(
                R.string.onextbox_reference_libsu_title,
                R.string.onextbox_reference_libsu_summary,
                "https://github.com/topjohnwu/libsu",
            ),
            ProjectReference(
                R.string.onextbox_reference_hidden_api_bypass_title,
                R.string.onextbox_reference_hidden_api_bypass_summary,
                "https://github.com/LSPosed/AndroidHiddenApiBypass",
            ),
            ProjectReference(
                R.string.onextbox_reference_yukihook_api_title,
                R.string.onextbox_reference_yukihook_api_summary,
                "https://github.com/HighCapable/YukiHookAPI",
            ),
            ProjectReference(
                R.string.onextbox_reference_xposed_api_title,
                R.string.onextbox_reference_xposed_api_summary,
                "https://github.com/libxposed/api",
            ),
            ProjectReference(
                R.string.onextbox_reference_xposed_service_title,
                R.string.onextbox_reference_xposed_service_summary,
                "https://github.com/libxposed/service",
            ),
            ProjectReference(
                R.string.onextbox_reference_material_kolor_title,
                R.string.onextbox_reference_material_kolor_summary,
                "https://github.com/jordond/MaterialKolor",
            ),
            ProjectReference(
                R.string.onextbox_reference_jetpack_compose_title,
                R.string.onextbox_reference_jetpack_compose_summary,
                "https://developer.android.com/jetpack/compose",
            ),
            ProjectReference(
                R.string.onextbox_reference_androidx_title,
                R.string.onextbox_reference_androidx_summary,
                "https://developer.android.com/jetpack/androidx",
            ),
            ProjectReference(
                R.string.onextbox_reference_androidx_palette_title,
                R.string.onextbox_reference_androidx_palette_summary,
                "https://developer.android.com/develop/ui/views/graphics/palette-colors",
            ),
        ),
    ),
    ReferenceGroup(
        R.string.onextbox_references_development_section,
        listOf(
            ProjectReference(
                R.string.onextbox_reference_kotlin_title,
                R.string.onextbox_reference_kotlin_summary,
                "https://kotlinlang.org/",
            ),
            ProjectReference(
                R.string.onextbox_reference_android_gradle_plugin_title,
                R.string.onextbox_reference_android_gradle_plugin_summary,
                "https://developer.android.com/build/releases/gradle-plugin",
            ),
            ProjectReference(
                R.string.onextbox_reference_ksp_title,
                R.string.onextbox_reference_ksp_summary,
                "https://github.com/google/ksp",
            ),
            ProjectReference(
                R.string.onextbox_reference_junit_title,
                R.string.onextbox_reference_junit_summary,
                "https://junit.org/junit4/",
            ),
            ProjectReference(
                R.string.onextbox_reference_espresso_title,
                R.string.onextbox_reference_espresso_summary,
                "https://developer.android.com/training/testing/espresso",
            ),
        ),
    ),
)
