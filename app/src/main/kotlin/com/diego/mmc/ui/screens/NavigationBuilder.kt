/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.ui.screens

import android.app.Activity
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.navArgument
import com.diego.mmc.constants.DarkModeKey
import com.diego.mmc.constants.Eminem
import com.diego.mmc.constants.PureBlackKey
import com.diego.mmc.ui.screens.artist.ArtistAlbumsScreen
import com.diego.mmc.ui.screens.artist.ArtistItemsScreen
import com.diego.mmc.ui.screens.artist.ArtistScreen
import com.diego.mmc.ui.screens.artist.ArtistSongsScreen
import com.diego.mmc.ui.screens.equalizer.EqScreen
import com.diego.mmc.ui.screens.equalizer.wizard.WizardScreen
import com.diego.mmc.ui.screens.library.LibraryScreen
import com.diego.mmc.ui.screens.playlist.AutoPlaylistScreen
import com.diego.mmc.ui.screens.playlist.CachePlaylistScreen
import com.diego.mmc.ui.screens.playlist.LocalPlaylistScreen
import com.diego.mmc.ui.screens.playlist.OnlinePlaylistScreen
import com.diego.mmc.ui.screens.playlist.TopPlaylistScreen
import com.diego.mmc.ui.screens.podcast.OnlinePodcastScreen
import com.diego.mmc.ui.screens.recognition.RecognitionHistoryScreen
import com.diego.mmc.ui.screens.recognition.RecognitionScreen
import com.diego.mmc.ui.screens.search.OnlineSearchResult
import com.diego.mmc.ui.screens.search.SearchScreen
import com.diego.mmc.ui.screens.settings.AboutScreen
import com.diego.mmc.ui.screens.settings.AiSettings
import com.diego.mmc.ui.screens.settings.AndroidAutoSettings
import com.diego.mmc.ui.screens.settings.AppearanceSettings
import com.diego.mmc.ui.screens.settings.AssistantSettings
import com.diego.mmc.ui.screens.settings.BackupAndRestore
import com.diego.mmc.ui.screens.settings.ContentSettings
import com.diego.mmc.ui.screens.settings.DarkMode
import com.diego.mmc.ui.screens.settings.EffectsSettingsScreen
import com.diego.mmc.ui.screens.settings.HealthSettings
import com.diego.mmc.ui.screens.settings.PlayerSettings
import com.diego.mmc.ui.screens.settings.PrivacySettings
import com.diego.mmc.ui.screens.settings.RomanizationSettings
import com.diego.mmc.ui.screens.settings.SettingsScreen
import com.diego.mmc.ui.screens.settings.StorageSettings
import com.diego.mmc.ui.screens.settings.ThemeScreen
import com.diego.mmc.ui.screens.settings.UpdaterScreen
import com.diego.mmc.ui.screens.settings.integrations.DiscordSettings
import com.diego.mmc.ui.screens.settings.integrations.IntegrationScreen
import com.diego.mmc.ui.screens.settings.integrations.LastFMSettings
import com.diego.mmc.ui.screens.settings.integrations.ListenTogetherSettings

import com.diego.mmc.ui.screens.wrapped.WrappedScreen
import com.diego.mmc.utils.rememberEnumPreference
import com.diego.mmc.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
fun NavGraphBuilder.navigationBuilder(
    navController: NavHostController,
    scrollBehavior: TopAppBarScrollBehavior,
    latestVersionName: String,
    activity: Activity,
    snackbarHostState: SnackbarHostState,
) {
    // Eminem Music (§5.2): el inicio es la página del artista Eminem.
    // La ruta "home" no cambia (la usan el bottom nav, los atajos y
    // routeIndexMap). Se pasa el browseId por el SavedStateHandle porque
    // ArtistViewModel lo lee de ahí ("artistId").
    composable(Screens.Home.route) { backStackEntry ->
        backStackEntry.savedStateHandle["artistId"] = Eminem.BROWSE_ID
        ArtistScreen(navController)
    }

    composable(Screens.Search.route) { backStackEntry ->
        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
        val isSystemInDarkTheme = isSystemInDarkTheme()
        val useDarkTheme =
            remember(darkTheme, isSystemInDarkTheme) {
                if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
            }
        val pureBlack =
            remember(pureBlackEnabled, useDarkTheme) {
                pureBlackEnabled && useDarkTheme
            }
        SearchScreen(
            pureBlack = pureBlack,
            savedStateHandle = backStackEntry.savedStateHandle
        )
    }

    composable(Screens.Library.route) {
        LibraryScreen()
    }

    composable(Screens.ListenTogether.route) {
        ListenTogetherScreen(navController, showTopBar = false)
    }

    composable(
        route = "listen_together_from_topbar",
    ) {
        ListenTogetherScreen(navController, showTopBar = true)
    }

    composable("history") {
        HistoryScreen(navController)
    }

    // M Music v1.8 (#22, #49): Recuerdos (lo que escuchabas antes y duplicadas).
    composable("memories") {
        MemoriesScreen(navController)
    }

    composable("stats") {
        StatsScreen(navController)
    }

    composable("mood_and_genres") {
        MoodAndGenresScreen(navController)
    }

    composable("account") {
        AccountScreen(navController)
    }

    composable("new_release") {
        NewReleaseScreen(navController)
    }

    composable("charts_screen") {
        ChartsScreen(navController)
    }

    composable(
        route = "browse/{browseId}",
        arguments =
            listOf(
                navArgument("browseId") {
                    type = NavType.StringType
                },
            ),
    ) {
        BrowseScreen(
            navController,
            it.arguments?.getString("browseId"),
        )
    }

    composable(
        route = "search/{query}",
        arguments =
            listOf(
                navArgument("query") {
                    type = NavType.StringType
                },
            ),
        enterTransition = {
            fadeIn(tween(250))
        },
        exitTransition = {
            if (targetState.destination.route?.startsWith("search/") == true) {
                fadeOut(tween(200))
            } else {
                fadeOut(tween(200)) + slideOutHorizontally { -it / 2 }
            }
        },
        popEnterTransition = {
            if (initialState.destination.route?.startsWith("search/") == true) {
                fadeIn(tween(250))
            } else {
                fadeIn(tween(250)) + slideInHorizontally { -it / 2 }
            }
        },
        popExitTransition = {
            fadeOut(tween(200))
        },
    ) { backStackEntry ->
        OnlineSearchResult(
            savedStateHandle = backStackEntry.savedStateHandle
        )

    }

    composable(
        route = "album/{albumId}",
        arguments =
            listOf(
                navArgument("albumId") {
                    type = NavType.StringType
                },
            ),
    ) {
        AlbumScreen(navController)
    }

    composable(
        route = "artist/{artistId}?isPodcastChannel={isPodcastChannel}",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
                navArgument("isPodcastChannel") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
    ) {
        ArtistScreen(navController)
    }

    composable(
        route = "artist/{artistId}/songs",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        ArtistSongsScreen(navController)
    }

    composable(
        route = "artist/{artistId}/albums",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        ArtistAlbumsScreen(navController, scrollBehavior)
    }

    composable(
        route = "artist/{artistId}/items?browseId={browseId}?params={params}",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
                navArgument("browseId") {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument("params") {
                    type = NavType.StringType
                    nullable = true
                },
            ),
    ) {
        ArtistItemsScreen(navController)
    }

    composable(
        route = "online_playlist/{playlistId}",
        arguments =
            listOf(
                navArgument("playlistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        OnlinePlaylistScreen(navController)
    }

    composable(
        route = "online_podcast/{podcastId}",
        arguments =
            listOf(
                navArgument("podcastId") {
                    type = NavType.StringType
                },
            ),
    ) {
        OnlinePodcastScreen(navController, scrollBehavior)
    }

    composable(
        route = "local_playlist/{playlistId}",
        arguments =
            listOf(
                navArgument("playlistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        LocalPlaylistScreen(navController)
    }

    composable(
        route = "auto_playlist/{playlist}",
        arguments =
            listOf(
                navArgument("playlist") {
                    type = NavType.StringType
                },
            ),
    ) {
        AutoPlaylistScreen(navController)
    }

    composable(
        route = "cache_playlist/{playlist}",
        arguments =
            listOf(
                navArgument("playlist") {
                    type = NavType.StringType
                },
            ),
    ) {
        CachePlaylistScreen(navController)
    }

    composable(
        route = "top_playlist/{top}",
        arguments =
            listOf(
                navArgument("top") {
                    type = NavType.StringType
                },
            ),
    ) {
        TopPlaylistScreen(navController)
    }

    composable(
        route = "youtube_browse/{browseId}?params={params}",
        arguments =
            listOf(
                navArgument("browseId") {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument("params") {
                    type = NavType.StringType
                    nullable = true
                },
            ),
    ) {
        YouTubeBrowseScreen(navController)
    }

    composable("settings") {
        SettingsScreen(navController, latestVersionName)
    }

    composable("settings/appearance") {
        AppearanceSettings(navController, snackbarHostState)
    }

    composable("settings/appearance/theme") {
        ThemeScreen(navController)
    }

    composable("settings/content") {
        ContentSettings(navController)
    }

    composable("settings/content/romanization") {
        RomanizationSettings(navController)
    }

    composable("settings/ai") {
        AiSettings(navController)
    }

    composable("settings/player") {
        PlayerSettings(navController)
    }

    // M Music v1.10 (efectos #84–#93).
    composable("settings/effects") {
        EffectsSettingsScreen(navController)
    }

    composable("hearing_test") {
        HearingTestScreen(navController)
    }

    composable("visualizer") {
        VisualizerScreen(navController)
    }

    composable("settings/storage") {
        StorageSettings(navController)
    }

    composable("settings/privacy") {
        PrivacySettings(navController)
    }

    composable("settings/backup_restore") {
        BackupAndRestore(navController)
    }

    composable("settings/integrations") {
        IntegrationScreen(navController)
    }

    composable("settings/integrations/discord") {
        DiscordSettings(navController)
    }

    composable("settings/integrations/lastfm") {
        LastFMSettings(navController)
    }

    composable(route = "settings/integrations/listen_together") {
        ListenTogetherSettings(navController)
    }

    composable("settings/updater") {
        UpdaterScreen(navController)
    }

    composable("settings/about") {
        AboutScreen(navController)
    }

    composable("login") {
        LoginScreen(navController)
    }

    composable("switch_channel") {
        LoginScreen(
            navController = navController,
            isSwitchingChannel = true,
        )
    }

    composable("wrapped") {
        WrappedScreen()
    }

    composable("equalizer") {
        EqScreen()
    }

    // M Music v1.10 (#9): Modo DJ.
    composable("dj_mode") {
        DJScreen(navController)
    }

    // M Music v1.10 (#101–#109): rutinas, lugares y cápsulas.
    composable("routines") {
        RoutinesScreen(navController)
    }

    // M Music v1.10 (grupo 7): ajustes del asistente por voz.
    composable("settings/assistant") {
        AssistantSettings(navController)
    }

    // M Music v1.10 (grupo 8): salud y bienestar.
    composable("settings/health") {
        HealthSettings(navController)
    }
    composable("breathing") {
        BreathingScreen(navController)
    }
    composable("compass") {
        CompassScreen(navController)
    }
    composable("desk_clock") {
        DeskClockScreen(navController)
    }
    composable("dedications") {
        DedicationsScreen(navController)
    }

    // M Music v1.10 (grupo 9): rankings.
    composable("rankings") {
        RankingsScreen(navController)
    }

    // M Music v1.10 (#146): modo prestado.
    composable("borrowed_mode") {
        BorrowedModeScreen(navController)
    }

    // M Music v1.10 (#23): radio por estado de ánimo.
    composable("mood_radio") {
        MoodRadioScreen(navController)
    }

    composable("eq_wizard") {
        WizardScreen(onNavigateBack = {
            navController.popBackStack()
        })
    }

    composable(
        route = "recognition?autoStart={autoStart}",
        arguments =
            listOf(
                navArgument("autoStart") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
    ) {
        RecognitionScreen(navController, it.arguments?.getBoolean("autoStart") ?: false)
    }

    // M Music v1.10 (#99, #100): asistente por voz.
    composable(
        route = "voice_assistant?autoStart={autoStart}",
        arguments =
            listOf(
                navArgument("autoStart") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
    ) {
        VoiceAssistantScreen(navController, it.arguments?.getBoolean("autoStart") ?: false)
    }

    composable("recognition_history") {
        RecognitionHistoryScreen(navController)
    }
    composable("settings/android_auto") {
        AndroidAutoSettings(navController)
    }
}
