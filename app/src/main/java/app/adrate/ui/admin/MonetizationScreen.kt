package app.adrate.ui.admin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.ads.InterstitialPolicy
import app.adrate.ads.PausePricing
import app.adrate.data.AdminSettings
import app.adrate.data.AppConfig
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.SectionTitle
import app.adrate.ui.common.appViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** Text fields of the monetization form; parsed and range-checked like the database CHECKs. */
data class MonetizationForm(
    val admobEnabled: Boolean,
    val everyN: String,
    val minIntervalS: String,
    val pauseEnabled: Boolean,
    val price1h: String,
    val price24h: String,
    val pauseMaxHours: String,
    val dailyCap: String,
    val termsVersion: String,
    val minAppVersion: String,
    val ecpm: String,
    val pointValue: String,
    val poolPercent: String,
    val ratingsPerHour: String,
    val margin: String,
) {
    fun config(): AppConfig? {
        return AppConfig(
            termsVersion = termsVersion.toIntOrNull()?.takeIf { it >= 1 } ?: return null,
            dailyRatingCap = dailyCap.toIntOrNull()?.takeIf { it in 1..1000 } ?: return null,
            admobEnabled = admobEnabled,
            interstitialEveryN = everyN.toIntOrNull()?.takeIf { it in InterstitialPolicy.MIN_EVERY_N..50 } ?: return null,
            interstitialMinIntervalS = minIntervalS.toIntOrNull()?.takeIf { it in 30..3600 } ?: return null,
            pauseEnabled = pauseEnabled,
            pausePrice1h = price1h.toIntOrNull()?.takeIf { it > 0 } ?: return null,
            pausePrice24h = price24h.toIntOrNull()?.takeIf { it > 0 } ?: return null,
            pauseMaxHours = pauseMaxHours.toIntOrNull()?.takeIf { it in 1..720 } ?: return null,
            minAppVersion = minAppVersion.toIntOrNull()?.takeIf { it >= 0 } ?: return null,
        )
    }

    fun settings(): AdminSettings? {
        return AdminSettings(
            ecpmEstimateUsd = ecpm.toDecimal()?.takeIf { it >= 0 } ?: return null,
            pointValueUsd = pointValue.toDecimal()?.takeIf { it > 0 } ?: return null,
            payoutPoolPercent = poolPercent.toDecimal()?.takeIf { it in 0.0..90.0 } ?: return null,
            assumedRatingsPerHour = ratingsPerHour.toDecimal()?.takeIf { it > 0 } ?: return null,
            pauseMargin = margin.toDecimal()?.takeIf { it >= 1.0 } ?: return null,
        )
    }

    companion object {
        fun from(c: AppConfig, s: AdminSettings) = MonetizationForm(
            admobEnabled = c.admobEnabled,
            everyN = c.interstitialEveryN.toString(),
            minIntervalS = c.interstitialMinIntervalS.toString(),
            pauseEnabled = c.pauseEnabled,
            price1h = c.pausePrice1h.toString(),
            price24h = c.pausePrice24h.toString(),
            pauseMaxHours = c.pauseMaxHours.toString(),
            dailyCap = c.dailyRatingCap.toString(),
            termsVersion = c.termsVersion.toString(),
            minAppVersion = c.minAppVersion.toString(),
            ecpm = s.ecpmEstimateUsd.plain(),
            pointValue = s.pointValueUsd.plain(),
            poolPercent = s.payoutPoolPercent.plain(),
            ratingsPerHour = s.assumedRatingsPerHour.plain(),
            margin = s.pauseMargin.plain(),
        )

        private fun String.toDecimal(): Double? = replace(',', '.').trim().toDoubleOrNull()
        private fun Double.plain(): String = java.math.BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()
    }
}

class MonetizationViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow<Load<MonetizationForm>>(Load.Loading)
    val form: StateFlow<Load<MonetizationForm>> = state
    private val savingState = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = savingState
    private val messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val message: SharedFlow<Int> = messages
    val adsConfigured: Boolean get() = container.interstitials.configured

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state.value = Load.Loading
            state.value = attempt { MonetizationForm.from(container.config.refresh(), container.admin.settings()) }
                .fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
        }
    }

    fun update(change: (MonetizationForm) -> MonetizationForm) =
        state.update { if (it is Load.Ready) Load.Ready(change(it.data)) else it }

    fun save() {
        val f = (state.value as? Load.Ready)?.data ?: return
        val config = f.config()
        val settings = f.settings()
        if (config == null || settings == null || savingState.value) return
        viewModelScope.launch {
            savingState.value = true
            attempt {
                container.admin.saveSettings(settings)
                container.config.save(config)
            }.onSuccess { messages.tryEmit(R.string.monetization_saved) }
                .onFailure { messages.tryEmit(RpcError.messageRes(it)) }
            savingState.value = false
        }
    }
}

/**
 * Ads switch, interstitial frequency, pause prices and the numbers behind them (SPEC §9, §10).
 * The calculator shows the minimum pause price that keeps the owner out of the negative.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonetizationScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> MonetizationViewModel(c) }
    val form by vm.form.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(vm) { vm.message.collect { snackbar.showSnackbar(resources.getString(it)) } }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.admin_monetization)) }, navigationIcon = { BackButton(onBack) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LoadContent(form, onRetry = vm::load, modifier = Modifier.padding(padding)) { f ->
            Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState())) {
                SectionTitle(stringResource(R.string.monetization_ads))
                SwitchRow(stringResource(R.string.monetization_admob), stringResource(R.string.monetization_admob_hint), f.admobEnabled) { v ->
                    vm.update { it.copy(admobEnabled = v) }
                }
                if (!vm.adsConfigured) {
                    Text(
                        stringResource(R.string.monetization_not_configured),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                FieldRow {
                    NumberField(f.everyN, stringResource(R.string.monetization_every_n), f.everyN.toIntOrNull() in InterstitialPolicy.MIN_EVERY_N..50) { v ->
                        vm.update { it.copy(everyN = v) }
                    }
                    NumberField(f.minIntervalS, stringResource(R.string.monetization_min_interval), f.minIntervalS.toIntOrNull() in 30..3600) { v ->
                        vm.update { it.copy(minIntervalS = v) }
                    }
                }
                Hint(stringResource(R.string.monetization_frequency_hint))

                SectionTitle(stringResource(R.string.monetization_pause))
                SwitchRow(stringResource(R.string.monetization_pause_enabled), stringResource(R.string.monetization_pause_hint), f.pauseEnabled) { v ->
                    vm.update { it.copy(pauseEnabled = v) }
                }
                FieldRow {
                    NumberField(f.price1h, stringResource(R.string.monetization_price_1h), (f.price1h.toIntOrNull() ?: 0) > 0) { v ->
                        vm.update { it.copy(price1h = v) }
                    }
                    NumberField(f.price24h, stringResource(R.string.monetization_price_24h), (f.price24h.toIntOrNull() ?: 0) > 0) { v ->
                        vm.update { it.copy(price24h = v) }
                    }
                }
                FieldRow {
                    NumberField(f.pauseMaxHours, stringResource(R.string.monetization_pause_max), f.pauseMaxHours.toIntOrNull() in 1..720) { v ->
                        vm.update { it.copy(pauseMaxHours = v) }
                    }
                    Spacer(Modifier.weight(1f))
                }

                SectionTitle(stringResource(R.string.monetization_economy))
                FieldRow {
                    DecimalField(f.ecpm, stringResource(R.string.monetization_ecpm)) { v -> vm.update { it.copy(ecpm = v) } }
                    DecimalField(f.pointValue, stringResource(R.string.monetization_point_value)) { v -> vm.update { it.copy(pointValue = v) } }
                }
                FieldRow {
                    DecimalField(f.poolPercent, stringResource(R.string.monetization_pool)) { v -> vm.update { it.copy(poolPercent = v) } }
                    DecimalField(f.ratingsPerHour, stringResource(R.string.monetization_ratings_per_hour)) { v ->
                        vm.update { it.copy(ratingsPerHour = v) }
                    }
                }
                FieldRow {
                    DecimalField(f.margin, stringResource(R.string.monetization_margin)) { v -> vm.update { it.copy(margin = v) } }
                    NumberField(f.dailyCap, stringResource(R.string.monetization_daily_cap), f.dailyCap.toIntOrNull() in 1..1000) { v ->
                        vm.update { it.copy(dailyCap = v) }
                    }
                }
                Calculator(f)

                SectionTitle(stringResource(R.string.monetization_advanced))
                FieldRow {
                    NumberField(f.termsVersion, stringResource(R.string.monetization_terms_version), (f.termsVersion.toIntOrNull() ?: 0) >= 1) { v ->
                        vm.update { it.copy(termsVersion = v) }
                    }
                    NumberField(f.minAppVersion, stringResource(R.string.monetization_min_version), f.minAppVersion.toIntOrNull() != null) { v ->
                        vm.update { it.copy(minAppVersion = v) }
                    }
                }
                Hint(stringResource(R.string.monetization_advanced_hint))

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = vm::save,
                    enabled = !saving && f.config() != null && f.settings() != null,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(52.dp),
                ) {
                    if (saving) CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.action_save))
                }
                if (f.config() == null || f.settings() == null) Hint(stringResource(R.string.monetization_invalid))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** What the current numbers mean: revenue per rating, the sustainable reward and minimum pause prices. */
@Composable
private fun Calculator(f: MonetizationForm) {
    val c = f.config()
    val s = f.settings()
    Card(
        Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.calc_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            if (c == null || s == null) {
                Text(stringResource(R.string.monetization_invalid), style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            val revenuePerRating = s.ecpmEstimateUsd / 1000.0 / c.interstitialEveryN
            val poolPerRating = revenuePerRating * s.payoutPoolPercent / 100.0
            val sustainablePoints = poolPerRating / s.pointValueUsd
            fun inputs(hours: Int) = PausePricing.Inputs(
                hours = hours,
                ratingsPerHour = s.assumedRatingsPerHour,
                maxRatingsPerDay = c.dailyRatingCap,
                everyN = c.interstitialEveryN,
                ecpmUsd = s.ecpmEstimateUsd,
                pointValueUsd = s.pointValueUsd,
                margin = s.pauseMargin,
            )
            val min1h = PausePricing.minimumPricePoints(inputs(1))
            val min24h = PausePricing.minimumPricePoints(inputs(24))
            CalcLine(stringResource(R.string.calc_revenue_per_rating), usd(revenuePerRating))
            CalcLine(stringResource(R.string.calc_pool_per_rating), usd(poolPerRating))
            CalcLine(stringResource(R.string.calc_sustainable_points), String.format(Locale.ROOT, "%.2f", sustainablePoints))
            CalcLine(stringResource(R.string.calc_min_1h), min1h.toString(), warn = c.pausePrice1h < min1h)
            CalcLine(stringResource(R.string.calc_min_24h), min24h.toString(), warn = c.pausePrice24h < min24h)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.calc_note), style = MaterialTheme.typography.bodySmall)
            if (c.pausePrice1h < min1h || c.pausePrice24h < min24h) {
                Text(
                    stringResource(R.string.calc_price_too_low),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun usd(v: Double): String = "$" + String.format(Locale.ROOT, "%.5f", v)

@Composable
private fun CalcLine(label: String, value: String, warn: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun FieldRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), content = content)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NumberField(
    value: String,
    label: String,
    valid: Boolean,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(7)) },
        label = { Text(label) },
        isError = !valid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.weight(1f).padding(end = 8.dp),
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DecimalField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' }.take(12)) },
        label = { Text(label) },
        isError = value.replace(',', '.').toDoubleOrNull() == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.weight(1f).padding(end = 8.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
    )
}
