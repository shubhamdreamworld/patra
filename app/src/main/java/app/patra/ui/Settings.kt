package app.patra.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.patra.BuildConfig
import app.patra.R
import app.patra.data.PageSize
import app.patra.data.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsState()
    val hasSig by vm.hasSignature.collectAsState()
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            title = { Text(stringResource(R.string.settings)) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SectionTitle(stringResource(R.string.appearance))
            Group {
                ThemeMode.entries.forEach { t ->
                    Choice(stringResource(when (t) { ThemeMode.System -> R.string.theme_system; ThemeMode.Light -> R.string.theme_light; ThemeMode.Dark -> R.string.theme_dark }),
                        s.theme == t) { vm.updateSettings { it.copy(theme = t) } }
                }
            }
            SectionTitle(stringResource(R.string.text_title))
            Group {
                SwitchRow(stringResource(R.string.auto_ocr), stringResource(R.string.auto_ocr_body), s.autoOcr) { v -> vm.updateSettings { it.copy(autoOcr = v) } }
            }
            SectionTitle(stringResource(R.string.pdf_settings))
            Group {
                SwitchRow(stringResource(R.string.searchable_pdf), stringResource(R.string.searchable_default_body), s.searchablePdf) { v -> vm.updateSettings { it.copy(searchablePdf = v) } }
                Text(stringResource(R.string.page_size), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                PageSize.entries.forEach { p ->
                    Choice(stringResource(when (p) { PageSize.Auto -> R.string.page_size_auto; PageSize.A4 -> R.string.page_size_a4; PageSize.Letter -> R.string.page_size_letter }),
                        s.pageSize == p) { vm.updateSettings { it.copy(pageSize = p) } }
                }
            }
            SectionTitle(stringResource(R.string.signature))
            Group {
                Link(stringResource(if (hasSig) R.string.redraw else R.string.draw_signature)) { vm.open(Route.SignaturePad) }
                if (hasSig) Link(stringResource(R.string.delete_signature)) { vm.deleteSignature() }
            }
            SectionTitle(stringResource(R.string.about))
            Group {
                Link(stringResource(R.string.about_privacy_licences)) { vm.open(Route.About) }
                Text("Patra ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { content() }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null); Spacer(Modifier.width(12.dp)); Text(label)
    }
}

@Composable
private fun Link(label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private class Lib(val name: String, val licence: String, val note: String? = null)

private val LIBS = listOf(
    Lib("AndroidX (Core, Activity, Lifecycle, Fragment, WorkManager, Biometric, ExifInterface)", "Apache License 2.0"),
    Lib("AndroidX CameraX (Book mode camera)", "Apache License 2.0"),
    Lib("Book mode picture processing (page finding, spine split, curve flattening, deskew, Sauvola black-and-white): written for Patra; the flattening follows the idea of page-dewarp by Matt Zucker", "Patra's own code (idea: MIT)"),
    Lib("Jetpack Compose, Material 3, Material Icons", "Apache License 2.0"),
    Lib("Kotlin standard library, kotlinx.coroutines", "Apache License 2.0"),
    Lib("PdfBox-Android 2.0.27.0 (port of Apache PDFBox)", "Apache License 2.0"),
    Lib("Bouncy Castle (pulled in by PdfBox-Android)", "MIT-style Bouncy Castle Licence"),
    Lib("Google ML Kit Document Scanner (Google Play services)", "ML Kit Terms of Service (free, closed source)"),
    Lib("Google ML Kit Text Recognition v2, Latin and Devanagari (bundled models)", "ML Kit Terms of Service (free, closed source)"),
    Lib("Liberation Sans (inside PdfBox-Android, for the hidden text of searchable PDFs)", "SIL Open Font License 1.1"),
    Lib("Noto Sans Devanagari and other Noto fonts (read from the phone, not shipped)", "SIL Open Font License 1.1"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(vm: AppViewModel) {
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            title = { Text(stringResource(R.string.about_privacy_licences)) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SectionTitle(stringResource(R.string.privacy))
            Group { Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp)) }
            SectionTitle(stringResource(R.string.copyright_title))
            Group { Text(stringResource(R.string.copyright_body), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp)) }
            SectionTitle(stringResource(R.string.licences))
            Group {
                LIBS.forEach { l ->
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(l.name, style = MaterialTheme.typography.bodyMedium)
                        Text(l.licence, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
