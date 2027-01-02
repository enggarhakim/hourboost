package id.nggr.hourboost.ui.settings

import androidx.annotation.ArrayRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.nggr.hourboost.R
import id.nggr.hourboost.ui.components.Heading
import id.nggr.hourboost.ui.theme.Palette

class VersionChanges(val version: String, @param:ArrayRes val changes: Int)

/** What changed in each version, newest first. CHANGELOG.md has the long form. */
val CHANGELOG = listOf(
    VersionChanges("2.3.0", R.array.changes_2_3_0),
    VersionChanges("2.2.0", R.array.changes_2_2_0),
    VersionChanges("2.1.0", R.array.changes_2_1_0),
    VersionChanges("2.0.0", R.array.changes_2_0_0),
    VersionChanges("1.0.0", R.array.changes_1_0_0),
)

@Composable
internal fun Changes(title: String, changes: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Heading(title, Modifier.semantics { heading() })
        for (change in changes) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("-", style = MaterialTheme.typography.bodySmall, color = Palette.Accent)
                Text(change, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
            }
        }
    }
}

@Composable
internal fun InstalledChanges() {
    for (entry in CHANGELOG) Changes("# ${entry.version}", stringArrayResource(entry.changes).toList())
}
