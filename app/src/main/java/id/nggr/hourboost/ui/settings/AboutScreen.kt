package id.nggr.hourboost.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import id.nggr.hourboost.BuildConfig
import id.nggr.hourboost.R
import id.nggr.hourboost.ui.components.Command
import id.nggr.hourboost.ui.components.Gutter
import id.nggr.hourboost.ui.theme.Palette

/** Everything HourBoost is made with, and what each part is for. */
@Composable
fun AboutScreen(onBack: () -> Unit, onOpen: (url: String) -> Unit, onOpenLicenses: () -> Unit) {
    SubScreen(R.string.about, onBack) {
        LazyColumn {
            item {
                Note(stringResource(R.string.about_intro, BuildConfig.VERSION_NAME))
                Command(stringResource(R.string.license_texts), onOpenLicenses, Modifier.padding(horizontal = Gutter))
            }
            for (group in Sources.ALL) {
                item { Section(group.title) }
                items(group.sources) { SourceRow(it, onOpen) }
            }
            item { Note(stringResource(R.string.disclosure_body)) }
        }
    }
}

@Composable
private fun SourceRow(source: Source, onOpen: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onOpen(source.url) }
            .padding(horizontal = Gutter, vertical = 5.dp),
    ) {
        Text(source.name)
        Text(
            "${stringResource(source.purpose)}. ${source.license}",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextMuted,
        )
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val resources = LocalResources.current
    val paragraphs = remember(resources) {
        resources.openRawResource(R.raw.third_party_notices).bufferedReader().use { it.readText() }
            .split("\n\n")
    }
    SubScreen(R.string.license_texts, onBack) {
        LazyColumn {
            items(paragraphs) { Note(it) }
        }
    }
}

class Source(val name: String, val license: String, @param:StringRes val purpose: Int, val url: String)

class SourceGroup(@param:StringRes val title: Int, val sources: List<Source>)

/** Keep this in step with THIRD_PARTY_NOTICES.txt. `./gradlew checkSources` finds missing libraries. */
object Sources {
    private const val APACHE = "Apache-2.0"
    private const val MIT = "MIT"

    val ALL = listOf(
        SourceGroup(
            R.string.about_app,
            listOf(
                Source("HourBoost, Enggar Hakim", MIT, R.string.source_hourboost, "https://github.com/enggarhakim/hourboost"),
                Source("Issues", "GitHub", R.string.source_issues, "https://github.com/enggarhakim/hourboost/issues"),
            ),
        ),
        SourceGroup(
            R.string.about_references,
            listOf(
                Source("ArchiSteamFarm (ASF)", APACHE, R.string.source_asf, "https://github.com/JustArchiNET/ArchiSteamFarm"),
                Source("CardFarm-Android", MIT, R.string.source_cardfarm, "https://github.com/UntrustedGuy/CardFarm-Android"),
                Source("UpdogFarmer", "GPL-3.0", R.string.source_updog, "https://github.com/steevp/UpdogFarmer"),
            ),
        ),
        SourceGroup(
            R.string.about_steam,
            listOf(
                Source("JavaSteam", MIT, R.string.source_javasteam, "https://github.com/Longi94/JavaSteam"),
                Source("SteamKit", "LGPL-2.1", R.string.source_steamkit, "https://github.com/SteamRE/SteamKit"),
                Source("SteamDatabase Protobufs", "Valve", R.string.source_protobufs, "https://github.com/SteamDatabase/Protobufs"),
            ),
        ),
        SourceGroup(
            R.string.about_libraries,
            listOf(
                Source("Kotlin", APACHE, R.string.source_language, "https://github.com/JetBrains/kotlin"),
                Source("kotlinx.coroutines", APACHE, R.string.source_language, "https://github.com/Kotlin/kotlinx.coroutines"),
                Source("kotlinx.serialization", APACHE, R.string.source_language, "https://github.com/Kotlin/kotlinx.serialization"),
                Source("AndroidX, Jetpack Compose, Material 3", APACHE, R.string.source_androidx, "https://github.com/androidx/androidx"),
                Source("OkHttp", APACHE, R.string.source_network, "https://github.com/square/okhttp"),
                Source("Okio", APACHE, R.string.source_network, "https://github.com/square/okio"),
                Source("Protocol Buffers", "BSD-3-Clause", R.string.source_protobuf, "https://github.com/protocolbuffers/protobuf"),
                Source("Bouncy Castle", MIT, R.string.source_crypto, "https://www.bouncycastle.org/"),
                Source("ZXing", APACHE, R.string.source_qr, "https://github.com/zxing/zxing"),
                Source("Ktor", APACHE, R.string.source_support, "https://github.com/ktorio/ktor"),
                Source("kotlinx-io", APACHE, R.string.source_support, "https://github.com/Kotlin/kotlinx-io"),
                Source("Apache Commons Lang", APACHE, R.string.source_support, "https://github.com/apache/commons-lang"),
                Source("SLF4J", MIT, R.string.source_support, "https://github.com/qos-ch/slf4j"),
                Source("Guava ListenableFuture", APACHE, R.string.source_support, "https://github.com/google/guava"),
                Source("JSpecify", APACHE, R.string.source_support, "https://github.com/jspecify/jspecify"),
                Source("JetBrains Annotations", APACHE, R.string.source_support, "https://github.com/JetBrains/java-annotations"),
                Source("desugar_jdk_libs", "GPL-2.0 with Classpath Exception", R.string.source_support, "https://github.com/google/desugar_jdk_libs"),
            ),
        ),
        SourceGroup(
            R.string.about_design,
            listOf(
                Source("Ubuntu, Ubuntu Mono", "Ubuntu Font Licence 1.0", R.string.source_font, "https://design.ubuntu.com/font"),
                Source("Logo", MIT, R.string.source_logo, "https://github.com/enggarhakim/hourboost/blob/main/tools/logo.py"),
            ),
        ),
        SourceGroup(
            R.string.about_services,
            listOf(
                Source("Steam", "Valve", R.string.source_steam, "https://store.steampowered.com/subscriber_agreement/"),
                Source("GitHub Releases", "GitHub", R.string.source_github, "https://github.com/enggarhakim/hourboost/releases"),
            ),
        ),
        SourceGroup(
            R.string.about_tools,
            listOf(
                Source("Gradle", APACHE, R.string.source_build, "https://github.com/gradle/gradle"),
                Source("Android Gradle Plugin, R8, Android SDK", APACHE, R.string.source_build, "https://developer.android.com/build"),
                Source("GitHub Actions", MIT, R.string.source_build, "https://github.com/actions"),
                Source("android-emulator-runner", APACHE, R.string.source_test, "https://github.com/ReactiveCircus/android-emulator-runner"),
                Source("JUnit 4", "EPL-1.0", R.string.source_test, "https://github.com/junit-team/junit4"),
                Source("JSON-java", "Public Domain", R.string.source_test, "https://github.com/stleary/JSON-java"),
            ),
        ),
    )
}
