package com.scanni.app.ui.settings

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.scanni.app.BuildConfig
import com.scanni.app.R
import com.scanni.app.di.AppGraph
import com.scanni.app.domain.model.AppSettings
import com.scanni.app.domain.model.OcrScript
import com.scanni.app.domain.model.ThemeMode
import com.scanni.app.domain.repo.SettingsRepository
import com.scanni.app.ui.common.IconAction
import com.scanni.app.ui.common.Sheet
import com.scanni.app.ui.common.TextAction
import com.scanni.app.ui.common.graphViewModel
import com.scanni.app.ui.theme.LocalDarkTheme
import com.scanni.app.ui.theme.SystemBarIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    val settings: StateFlow<AppSettings?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun change(action: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { repository.action() }
    }
}

@Composable
fun SettingsScreen(graph: AppGraph, onBack: () -> Unit) {
    val viewModel = graphViewModel { SettingsViewModel(graph.settingsRepository) }
    val loaded by viewModel.settings.collectAsStateWithLifecycle()
    var licences by rememberSaveable { mutableStateOf(false) }

    SystemBarIcons(dark = !LocalDarkTheme.current)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        Row(Modifier.height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Sharp.ArrowBack, stringResource(R.string.cd_back), onBack)
            Text(stringResource(R.string.settings_title), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineMedium)
        }
        val settings = loaded ?: return@Column
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Heading(R.string.settings_section_scanning)
            SwitchRow(R.string.settings_auto_capture, R.string.settings_auto_capture_desc, settings.autoCapture) {
                viewModel.change { setAutoCapture(it) }
            }
            SwitchRow(R.string.settings_start_camera, R.string.settings_start_camera_desc, settings.startWithCamera) {
                viewModel.change { setStartWithCamera(it) }
            }
            Line()
            Heading(R.string.settings_section_ocr)
            ChoiceRow(R.string.settings_ocr_latin, R.string.settings_ocr_latin_desc, settings.ocrScript == OcrScript.LATIN) {
                viewModel.change { setOcrScript(OcrScript.LATIN) }
            }
            ChoiceRow(R.string.settings_ocr_arabic, R.string.settings_ocr_arabic_desc, settings.ocrScript == OcrScript.ARABIC) {
                viewModel.change { setOcrScript(OcrScript.ARABIC) }
            }
            Line()
            Heading(R.string.settings_section_appearance)
            ThemeSegments(settings.themeMode) { viewModel.change { setThemeMode(it) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchRow(R.string.settings_dynamic_color, R.string.settings_dynamic_color_desc, settings.dynamicColor) {
                    viewModel.change { setDynamicColor(it) }
                }
            }
            Line()
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                val mark = if (LocalDarkTheme.current) R.drawable.ic_mark_color else R.drawable.ic_mark_green
                Image(painterResource(mark), null, Modifier.size(44.dp))
                Titles("${stringResource(R.string.app_name)} ${BuildConfig.VERSION_NAME}", stringResource(R.string.settings_about_blurb), Modifier.padding(start = 16.dp))
            }
            TextAction(stringResource(R.string.settings_licences), { licences = true }, Modifier.padding(start = 4.dp, bottom = 16.dp))
        }
    }
    if (licences) LicencesSheet { licences = false }
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text), Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

@Composable
private fun Line() = HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun Titles(title: String, detail: String, modifier: Modifier) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SwitchRow(title: Int, detail: Int, on: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Titles(stringResource(title), stringResource(detail), Modifier.weight(1f).padding(end = 16.dp))
        val frame = Modifier.size(52.dp, 30.dp)
        Box(
            if (on) frame.background(colors.primary, MaterialTheme.shapes.small) else frame.border(2.dp, colors.outline, MaterialTheme.shapes.small),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.padding(horizontal = 6.dp).size(18.dp).background(if (on) colors.onPrimary else colors.outline, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun ChoiceRow(title: Int, detail: Int, on: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Titles(stringResource(title), stringResource(detail), Modifier.weight(1f).padding(end = 16.dp))
        Box(Modifier.size(22.dp).border(if (on) 7.dp else 2.dp, if (on) colors.primary else colors.outline, CircleShape))
    }
}

@Composable
private fun ThemeSegments(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().height(48.dp)
            .border(1.5.dp, colors.outline, MaterialTheme.shapes.small).padding(1.5.dp),
    ) {
        Segment(R.string.settings_theme_system, selected == ThemeMode.SYSTEM) { onSelect(ThemeMode.SYSTEM) }
        Segment(R.string.settings_theme_light, selected == ThemeMode.LIGHT) { onSelect(ThemeMode.LIGHT) }
        Segment(R.string.settings_theme_dark, selected == ThemeMode.DARK) { onSelect(ThemeMode.DARK) }
    }
}

@Composable
private fun RowScope.Segment(label: Int, on: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.weight(1f).fillMaxHeight()
            .background(if (on) colors.primary else colors.surface, RoundedCornerShape(2.dp))
            .selectable(on, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(stringResource(label), color = if (on) colors.onPrimary else colors.onSurface, style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun LicencesSheet(onDismiss: () -> Unit) {
    val assets = LocalContext.current.assets
    val text by produceState("") {
        value = withContext(Dispatchers.IO) {
            assets.list("licenses").orEmpty().sorted().joinToString("\n\n\n") { name ->
                assets.open("licenses/$name").bufferedReader().use { it.readText() }.trim()
            }
        }
    }
    Sheet(stringResource(R.string.settings_licences), onDismiss) {
        Text(
            text, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
