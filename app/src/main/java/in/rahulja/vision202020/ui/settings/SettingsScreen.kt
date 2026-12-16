package `in`.rahulja.vision202020.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.settings.UserPreferences

/**
 * Settings screen scaffold: top bar, error snackbar and the scrolling section
 * list. Section content lives in `SettingsSections.kt`; callbacks arrive as one
 * [SettingsActions] holder.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(preferences: UserPreferences, actions: SettingsActions, modifier: Modifier = Modifier) {
    val snackbarHostState = remember { SnackbarHostState() }
    val preferencesErrorMessage = stringResource(R.string.preferences_error_message)
    // Sequential collection: each error event shows its own snackbar, none is lost to a
    // replayed flag and a second failure cannot be swallowed while the first is showing.
    LaunchedEffect(actions.preferencesErrorEvents) {
        actions.preferencesErrorEvents.collect {
            snackbarHostState.showSnackbar(preferencesErrorMessage)
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        val context = LocalContext.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ThemeSection(preferences, actions)
            DurationsSection(preferences, actions)
            NaturalBreakSection(preferences, actions)
            LongBreakSection(preferences, actions)
            BreakSuggestionsSection(preferences, actions)
            EnforcementSection(preferences, actions)
            AlertsSection(preferences, actions)
            StartupSection(preferences, actions)
            BatterySection(preferences, actions, context)
            AboutSection(preferences, context)
        }
    }
}
