package io.github.raghavsatyadev.wardenplus.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.raghavsatyadev.appkit.components.EcosystemApps
import io.github.raghavsatyadev.appkit.components.RelatedAppsSection
import io.github.raghavsatyadev.appkit.diagnostics.ui.DiagnosticsSettingsSection
import io.github.raghavsatyadev.appkit.energy.EnergyIconButton
import io.github.raghavsatyadev.appkit.energy.EnergyScaffold
import io.github.raghavsatyadev.appkit.energy.EnergySectionHeader
import io.github.raghavsatyadev.appkit.energy.EnergyThemeSwitchRow
import io.github.raghavsatyadev.appkit.energy.GlassPanel
import io.github.raghavsatyadev.appkit.energy.LocalAppEnergyHue
import io.github.raghavsatyadev.appkit.energy.StageLight
import io.github.raghavsatyadev.appkit.energy.energyTopBarColors
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.updater.ui.UpdateSettingsRow
import io.github.raghavsatyadev.wardenplus.resources.Res
import io.github.raghavsatyadev.wardenplus.resources.shell_about
import io.github.raghavsatyadev.wardenplus.resources.shell_appearance
import io.github.raghavsatyadev.wardenplus.resources.shell_back
import io.github.raghavsatyadev.wardenplus.resources.shell_license
import io.github.raghavsatyadev.wardenplus.resources.shell_replay_onboarding
import io.github.raghavsatyadev.wardenplus.resources.shell_replay_onboarding_subtitle
import io.github.raghavsatyadev.wardenplus.resources.shell_settings
import io.github.raghavsatyadev.wardenplus.resources.shell_setup_guide
import io.github.raghavsatyadev.wardenplus.resources.shell_source
import io.github.raghavsatyadev.wardenplus.resources.shell_theme_dark
import io.github.raghavsatyadev.wardenplus.resources.shell_theme_light
import io.github.raghavsatyadev.wardenplus.resources.shell_updates
import io.github.raghavsatyadev.wardenplus.resources.shell_version
import org.jetbrains.compose.resources.stringResource

/**
 * Settings, stateless. [updateRow] is null when this build has no updater (the Play build), so the
 * Updates group is left out. [diagnostics] is AppKit's opt-in diagnostics section in the app;
 * previews pass a placeholder.
 */
@Composable
fun SettingsScreen(
  mode: AppThemeMode,
  onModeChange: (AppThemeMode) -> Unit,
  appVersion: String,
  onBack: () -> Unit,
  updateRow: (@Composable () -> Unit)?,
  modifier: Modifier = Modifier,
  onReplayOnboarding: (() -> Unit)? = null,
  diagnostics: @Composable () -> Unit = { DiagnosticsSettingsSection() },
) {
  val appHue = LocalAppEnergyHue.current

  EnergyScaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        windowInsets =
          WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        title = { Text(stringResource(Res.string.shell_settings), fontWeight = FontWeight.Bold) },
        colors = energyTopBarColors(),
        navigationIcon = {
          EnergyIconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(Res.string.shell_back),
            )
          }
        },
      )
    },
  ) { padding ->
    Box(modifier = Modifier.fillMaxSize()) {
      StageLight(hue = { appHue }, gain = { 0.28f })
      Column(
        modifier =
          Modifier.fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        val column = Modifier.widthIn(max = 672.dp).fillMaxWidth()
        val group = column.padding(horizontal = 16.dp)
        GlassPanel(shape = RoundedCornerShape(22.dp), modifier = group.padding(vertical = 6.dp)) {
          EnergyThemeSwitchRow(
            mode = mode,
            onModeChange = onModeChange,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            title = stringResource(Res.string.shell_appearance),
            lightLabel = stringResource(Res.string.shell_theme_light),
            darkLabel = stringResource(Res.string.shell_theme_dark),
          )
        }
        if (onReplayOnboarding != null) {
          SettingsGroup(stringResource(Res.string.shell_setup_guide), group) {
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable(onClick = onReplayOnboarding)
                  .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  stringResource(Res.string.shell_replay_onboarding),
                  style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                  stringResource(Res.string.shell_replay_onboarding_subtitle),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        // Already a titled card.
        Box(group.padding(vertical = 8.dp)) { diagnostics() }
        if (updateRow != null) {
          SettingsGroup(stringResource(Res.string.shell_updates), group) { updateRow() }
        }
        SettingsGroup(stringResource(Res.string.shell_about), group) {
          Column(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              stringResource(Res.string.shell_version, appVersion),
              style = MaterialTheme.typography.bodyLarge,
            )
            Text(
              stringResource(Res.string.shell_license),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val sourceText = stringResource(Res.string.shell_source)
            val linkColor = MaterialTheme.colorScheme.primary
            val linkAnnotated =
              remember(sourceText, linkColor) {
                buildAnnotatedString {
                  val urlDisplay = "github.com/raghavsatyadev/WardenPlus"
                  val idx = sourceText.indexOf(urlDisplay)
                  val linkStyle =
                    TextLinkStyles(
                      style =
                        SpanStyle(
                          color = linkColor,
                          textDecoration = TextDecoration.Underline,
                        )
                    )
                  if (idx >= 0) {
                    append(sourceText.substring(0, idx))
                    withLink(LinkAnnotation.Url("https://$urlDisplay", linkStyle)) {
                      append(urlDisplay)
                    }
                    append(sourceText.substring(idx + urlDisplay.length))
                  } else {
                    withLink(LinkAnnotation.Url("https://$urlDisplay", linkStyle)) {
                      append(sourceText)
                    }
                  }
                }
              }
            Text(
              text = linkAnnotated,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        RelatedAppsSection(
          apps =
            listOfNotNull(
              EcosystemApps.AndroidWorld,
              EcosystemApps.TVFreedom,
              EcosystemApps.ReleaseDeck.takeIf { updateRow != null },
            ),
          modifier = group,
        )
      }
    }
  }
}

@Composable
private fun SettingsGroup(
  title: String,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    EnergySectionHeader(title = title)
    GlassPanel(
      shape = RoundedCornerShape(22.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
  }
}

@Composable
private fun SettingsPreview(start: AppThemeMode) {
  var mode by remember { mutableStateOf(start) }
  WardenPlusTheme(mode) {
    SettingsScreen(
      mode = mode,
      onModeChange = { mode = it },
      appVersion = "1.4.8",
      onBack = {},
      updateRow = { UpdateSettingsRow(currentVersion = "1.4.8", checking = false, onCheck = {}) },
      onReplayOnboarding = {},
      diagnostics = {
        Text("Diagnostics are off", Modifier.padding(16.dp))
      },
    )
  }
}

@Preview
@Composable
private fun SettingsDarkPreview() = SettingsPreview(AppThemeMode.DARK)

@Preview
@Composable
private fun SettingsLightPreview() = SettingsPreview(AppThemeMode.LIGHT)
