package com.mi.oruviax.ui

import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mi.oruviax.R
import com.mi.oruviax.scopes.*
import com.mi.oruviax.scopes.esim.*
import com.mi.oruviax.ui.navigation.Page
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun EsimContent(kit: UiKit, open: (Page) -> Unit, content: Slot) {
    val context = LocalContext.current
    val google = remember(context) { RegionalAppPackages.googleEsim(context) }
    if (!google) {
        kit.Group(null, listOf<Slot>({
            kit.Item(stringResource(R.string.feature_esim_legal_warning_title),
                summary = stringResource(R.string.feature_esim_legal_warning_summary))
        }))
        content()
    }
    kit.Group(null, listOf<Slot>({
        kit.Item(stringResource(R.string.feature_group_esim_diagnostics),
            summary = stringResource(R.string.feature_esim_diagnostics_entry_summary),
            onClick = { open(Page.EsimDiagnostics) }, trailing = { kit.Chevron() })
    }))
}

@Composable
internal fun EsimRegionRow(kit: UiKit, state: AppSettingsState, store: AppSettingsStore, message: String?) {
    val context = LocalContext.current
    val restricted by produceState<Boolean?>(null, context) {
        value = withContext(Dispatchers.IO) { CurrentNetworkCountryGuard.isChina(context) }
    }
    val override = state.options.on(Option.EsimOverride)
    val available = override || restricted == false
    val editable = state.editable(Option.EsimRegion)
    LaunchedEffect(restricted, override, editable) {
        if (editable && restricted == true && !override && state.options.on(Option.EsimRegion)) {
            store.change(Option.EsimRegion, 0)
        }
    }
    // Listen passively until the original ten-second hold completes. Normal taps belong to the switch.
    val hold = if (!editable) Modifier else Modifier.pointerInput(override) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val released = withTimeoutOrNull(10_000L) {
                waitForUpOrCancellation(PointerEventPass.Initial)
                true
            }
            if (released == null) {
                store.change(Option.EsimOverride, if (override) 0 else 1)
                Toast.makeText(context, if (override) R.string.feature_esim_region_override_disabled
                    else R.string.feature_esim_region_override_enabled, Toast.LENGTH_SHORT).show()
                waitForUpOrCancellation(PointerEventPass.Initial)?.consume()
            }
        }
    }
    Box(hold) {
        kit.FeatureSwitch(R.string.feature_esim_region_bypass_title,
            state.options.on(Option.EsimRegion) && available,
            if (editable && restricted == true && !available)
                stringResource(R.string.feature_esim_region_bypass_unavailable_summary) else message,
            enabled = editable && available,
        ) { store.change(Option.EsimRegion, if (it) 1 else 0) }
    }
}

@Composable
internal fun EsimDiagnosticsPage(kit: UiKit, back: () -> Unit) {
    val context = LocalContext.current
    val state by context.appSettingsStore.state.collectAsStateWithLifecycle()
    var snapshot by remember { mutableStateOf<EsimDiagnosticsSnapshot?>(null) }
    var refresh by rememberSaveable { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(context, refresh) {
        refreshing = true
        try {
            val start = System.currentTimeMillis()
            snapshot = withContext(Dispatchers.IO) { EsimDiagnosticsStore.read(context) }
            if (!withContext(Dispatchers.IO) { EsimDiagnosticsStore.requestRefresh(context) }) return@LaunchedEffect
            repeat(16) { attempt ->
                delay(if (attempt == 0) 300L else 750L)
                withContext(Dispatchers.IO) { EsimDiagnosticsStore.read(context) }?.let {
                    snapshot = it
                    if (it.capturedAtMillis >= start) return@LaunchedEffect
                }
            }
        } finally { refreshing = false }
    }
    kit.Frame(stringResource(R.string.feature_group_esim_diagnostics), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            EsimDiagnosticsContent(kit, snapshot, state.options.on(Option.EsimRegion), state.options.on(Option.EsimCount),
                state.options.on(Option.EsimConfirmation), refreshing) { if (!refreshing) refresh++ }
        }
    }
}

@Composable
private fun EsimDiagnosticsContent(
    kit: UiKit,
    snapshot: EsimDiagnosticsSnapshot?,
    regionRestrictionBypassEnabled: Boolean,
    profileLimitBypassEnabled: Boolean,
    confirmationCodePromptEnabled: Boolean,
    refreshing: Boolean = false,
    onRefresh: () -> Unit,
) {
    val rows = mutableListOf<Slot>()
    val googleEsim = RegionalAppPackages.googleEsim(LocalContext.current)
    val unknown = stringResource(R.string.feature_esim_diag_unknown)
    val on = stringResource(R.string.feature_esim_diag_on)
    val off = stringResource(R.string.feature_esim_diag_off)
    val yes = stringResource(R.string.feature_esim_diag_yes)
    val no = stringResource(R.string.feature_esim_diag_no)
    val normal = stringResource(R.string.feature_esim_diag_normal)
    val notRecorded = stringResource(R.string.feature_esim_diag_not_recorded)
    fun textOrUnknown(value: String?): String = value?.takeIf { it.isNotBlank() } ?: unknown
    fun state(value: Boolean?): String = when (value) {
        true -> on
        false -> off
        null -> unknown
    }
    fun support(value: Boolean?): String = when (value) {
        true -> yes
        false -> no
        null -> unknown
    }
    if (snapshot == null || !snapshot.hookReady) {
        rows.add {
            kit.Item(
                title = stringResource(R.string.feature_esim_diagnostics_waiting_title),
                summary = stringResource(R.string.feature_esim_diagnostics_waiting_summary),
            )
        }
    } else {
        val power = when (snapshot.powerState) {
            "on" -> on
            "off" -> off
            else -> unknown
        }
        val availableMemory = buildString {
            append("NV ")
            append(snapshot.freeNonVolatileMemory?.toString() ?: unknown)
            append(" · V ")
            append(snapshot.freeVolatileMemory?.toString() ?: unknown)
        }
        rows.add {
            kit.Item(
                title = stringResource(R.string.feature_esim_diagnostics_euicc_title),
                summary = if (googleEsim) stringResource(R.string.esim_google_euicc_summary,
                    textOrUnknown(snapshot.eidMasked), textOrUnknown(snapshot.firmwareVersion), support(snapshot.mepSupported))
                else stringResource(
                    R.string.feature_esim_diagnostics_euicc_summary,
                    power,
                    textOrUnknown(snapshot.eidMasked),
                    textOrUnknown(snapshot.firmwareVersion),
                    textOrUnknown(snapshot.ppVersion),
                    textOrUnknown(snapshot.svn),
                    support(snapshot.mepSupported),
                    availableMemory,
                ),
            )
        }

        rows.add {
            kit.Item(
                title = stringResource(R.string.feature_esim_diagnostics_profiles_title),
                summary = if (googleEsim) stringResource(R.string.esim_google_profiles_summary,
                    snapshot.profileCount?.toString() ?: unknown, snapshot.enabledProfileCount?.toString() ?: unknown)
                else stringResource(
                    R.string.feature_esim_diagnostics_profiles_summary,
                    snapshot.profileCount?.toString() ?: unknown,
                    snapshot.operationalProfileCount?.toString() ?: unknown,
                    snapshot.enabledProfileCount?.toString() ?: unknown,
                    snapshot.profileLimit?.toString() ?: unknown,
                    if (profileLimitBypassEnabled) on else off,
                ),
            )
        }
        snapshot.profiles.forEachIndexed { index, profile ->
            rows.add {
                EsimProfileDiagnosticRow(kit,
                    index = index,
                    profile = profile,
                    unknown = unknown,
                    enabledText = on,
                    disabledText = off,
                )
            }
        }

        val binding = snapshot.bindingResult.takeIf { it.isNotBlank() }?.let { code ->
            if (code == "9000") normal else stringResource(
                R.string.feature_esim_diag_abnormal_code,
                code,
            )
        } ?: unknown
        rows.add {
            kit.Item(
                title = stringResource(R.string.feature_esim_diagnostics_environment_title),
                summary = if (googleEsim) stringResource(R.string.esim_google_environment_summary,
                    state(snapshot.networkAvailable), textOrUnknown(snapshot.networkCountries), state(snapshot.locationEnabled))
                else stringResource(
                    R.string.feature_esim_diagnostics_environment_summary,
                    state(snapshot.networkAvailable),
                    textOrUnknown(snapshot.networkCountries),
                    state(snapshot.locationEnabled),
                    binding,
                    textOrUnknown(snapshot.smdpAddress),
                ),
            )
        }

        val downloadResult = when (snapshot.lastDownloadResult) {
            null -> notRecorded
            0 -> normal
            -1 -> stringResource(R.string.feature_esim_diag_result_invalid_code)
            1020 -> stringResource(R.string.feature_esim_diag_result_no_network)
            1021 -> stringResource(R.string.feature_esim_diag_result_unknown_smdp)
            1022 -> stringResource(R.string.feature_esim_diag_result_domestic_profile_abroad)
            1023 -> stringResource(R.string.feature_esim_diag_result_location_permission)
            1024 -> stringResource(R.string.feature_esim_diag_result_location_unknown)
            1025 -> stringResource(R.string.feature_esim_diag_result_location_off)
            1026 -> stringResource(R.string.feature_esim_diag_result_profile_limit)
            1027 -> stringResource(R.string.feature_esim_diag_result_profile_query)
            1028 -> stringResource(R.string.feature_esim_diag_result_euicc_open)
            1030 -> stringResource(R.string.feature_esim_diag_result_country_check)
            1031 -> stringResource(R.string.feature_esim_diag_result_binding)
            else -> stringResource(
                R.string.feature_esim_diag_result_code,
                snapshot.lastDownloadResult,
            )
        }
        rows.add {
            kit.Item(
                title = stringResource(R.string.feature_esim_diagnostics_module_title),
                summary = stringResource(
                    R.string.feature_esim_diagnostics_module_summary,
                    if (regionRestrictionBypassEnabled) on else off,
                    if (confirmationCodePromptEnabled) on else off,
                    downloadResult,
                ),
            )
        }
    }

    val updatedAt = snapshot?.capturedAtMillis
        ?.takeIf { it > 0L }
        ?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(it)) }
        ?: unknown
    rows.add {
        kit.Item(
            enabled = !refreshing,
            title = stringResource(R.string.feature_esim_diagnostics_refresh_title),
            summary = stringResource(R.string.feature_esim_diagnostics_last_update, updatedAt),
            onClick = onRefresh,
        )
    }
    kit.Group(null, rows)
}

@Composable
private fun EsimProfileDiagnosticRow(
    kit: UiKit,
    index: Int,
    profile: EsimProfileDiagnostic,
    unknown: String,
    enabledText: String,
    disabledText: String,
) {
    val profileType = when (profile.profileClass) {
        0 -> stringResource(R.string.feature_esim_diag_profile_test)
        1 -> stringResource(R.string.feature_esim_diag_profile_provisioning)
        2 -> stringResource(R.string.feature_esim_diag_profile_operational)
        else -> unknown
    }
    fun textOrUnknown(value: String): String = value.takeIf { it.isNotBlank() } ?: unknown
    kit.Item(
        title = stringResource(R.string.feature_esim_diagnostics_profile_item_title, index + 1),
        summary = stringResource(
            R.string.feature_esim_diagnostics_profile_item_summary,
            textOrUnknown(profile.displayName),
            textOrUnknown(profile.serviceProviderName),
            textOrUnknown(profile.iccidMasked),
            if (profile.enabled) enabledText else disabledText,
            profileType,
            profile.portIndex?.toString() ?: unknown,
        ),
    )
}
