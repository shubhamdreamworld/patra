package app.patra.ui.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.patra.R
import app.patra.core.book.ColorMode
import app.patra.data.BookLayout

/** "Scan a book": title, author, layout, colour, reading direction — and the copyright note. */
@Composable
fun NewBookDialog(defaultTitle: String, onDismiss: () -> Unit, onCreate: (String, String, BookLayout, ColorMode, Boolean) -> Unit) {
    var title by remember { mutableStateOf(defaultTitle) }
    var author by remember { mutableStateOf("") }
    var layout by remember { mutableStateOf(BookLayout.Auto) }
    var mode by remember { mutableStateOf(ColorMode.Grey) }
    var rtl by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_book)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BookFields(title, { title = it }, author, { author = it }, layout, { layout = it }, mode, { mode = it }, rtl, { rtl = it })
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.book_tips), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.copyright_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(title.trim().ifEmpty { defaultTitle }, author.trim(), layout, mode, rtl) }) { Text(stringResource(R.string.start_scanning)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
