package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.audio.SoundManager
import com.example.data.UnblockDatabase
import com.example.data.UnblockRepository
import com.example.data.UserPreferences
import com.example.data.UserPreferencesRepository
import com.example.engine.CalendarUtils
import com.example.ui.components.EarnHintsDialog
import com.example.ui.daily.DailyScreen
import com.example.ui.game.GameScreen
import com.example.ui.game.GameViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.levels.LevelsScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.GameThemes
import com.example.ui.theme.LocalUnblockPalette
import com.example.ui.theme.UnblockTheme
import kotlinx.coroutines.launch

object Routes {
  const val HOME = "home"
  const val LEVELS = "levels"
  const val DAILY = "daily"
  const val SETTINGS = "settings"
  const val PLAY_LEVEL = "play/{levelNumber}"
  const val PLAY_DAILY = "play_daily/{dateIso}"
  const val PLAY_SPRINT = "play_sprint"

  fun playLevel(levelNumber: Int): String = "play/$levelNumber"

  fun playDaily(dateIso: String): String = "play_daily/$dateIso"
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val database = UnblockDatabase.getInstance(applicationContext)
    val prefsRepo = UserPreferencesRepository(applicationContext)
    val repository = UnblockRepository(database.unblockDao(), prefsRepo)
    val soundManager = SoundManager()

    setContent {
      DisposableEffect(Unit) { onDispose { soundManager.release() } }
      UnblockAppRoot(
        repository = repository,
        soundManager = soundManager,
        appContext = applicationContext,
      )
    }
  }
}

@Composable
fun UnblockAppRoot(
  repository: UnblockRepository,
  soundManager: SoundManager,
  appContext: android.content.Context,
) {
  val prefs by
    repository.userPreferences.collectAsStateWithLifecycle(initialValue = UserPreferences())
  val palette = remember(prefs.selectedThemeId) { GameThemes.byId(prefs.selectedThemeId) }

  LaunchedEffect(prefs.soundEnabled) {
    soundManager.setEnabled(prefs.soundEnabled)
    if (prefs.soundEnabled) {
      kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        soundManager.warmUpIfNeeded()
      }
    }
  }

  UnblockTheme(palette = palette) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME
    val showChrome =
      currentRoute in setOf(Routes.HOME, Routes.LEVELS, Routes.DAILY, Routes.SETTINGS)

    val levelRecordsMap by
      repository.levelRecordMap.collectAsStateWithLifecycle(initialValue = emptyMap())
    val tierBestTimes by
      repository.tierBestTimes.collectAsStateWithLifecycle(initialValue = emptyMap())
    val dailyStats by
      repository.dailyStreakStats.collectAsStateWithLifecycle(
        initialValue =
          com.example.data.DailyStreakStats(
            currentStreak = 0,
            bestStreak = 0,
            totalCompleted = 0,
            todayCompleted = false,
            todayRecord = null,
          )
      )
    val dailyHistory by
      repository.allDailyChallenges.collectAsStateWithLifecycle(initialValue = emptyList())
    val overallStats by
      repository.overallStats.collectAsStateWithLifecycle(initialValue = Triple(0, 0, 0))
    val coroutineScope = rememberCoroutineScope()
    var showEarnHintsDialog by remember { mutableStateOf(false) }
    var earnHintsStatusMessage by remember { mutableStateOf<String?>(null) }

    fun openEarnHints() {
      earnHintsStatusMessage = null
      showEarnHintsDialog = true
    }

    val topDestinations =
      listOf(
        Triple(Routes.HOME, stringResource(R.string.nav_play), Icons.Rounded.Home to Icons.Outlined.Home),
        Triple(Routes.LEVELS, stringResource(R.string.nav_levels), Icons.Rounded.GridView to Icons.Outlined.GridView),
        Triple(Routes.DAILY, stringResource(R.string.nav_daily), Icons.Rounded.CalendarToday to Icons.Outlined.CalendarToday),
        Triple(Routes.SETTINGS, stringResource(R.string.nav_settings), Icons.Rounded.Tune to Icons.Outlined.Tune),
      )

    fun navigateTopLevel(route: String) {
      navController.navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
      }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useRail = maxWidth >= 600.dp
      val activePalette = LocalUnblockPalette.current

      Scaffold(
        containerColor = activePalette.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
          if (showChrome && !useRail) {
            NavigationBar(containerColor = activePalette.surface) {
              topDestinations.forEach { (route, label, icons) ->
                val selected = currentRoute == route
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateTopLevel(route) },
                  icon = {
                    Icon(
                      imageVector = if (selected) icons.first else icons.second,
                      contentDescription = label,
                    )
                  },
                  label = { Text(label) },
                  modifier = Modifier.testTag("nav_$route"),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (showChrome && useRail) {
            NavigationRail(containerColor = activePalette.surface) {
              topDestinations.forEach { (route, label, icons) ->
                val selected = currentRoute == route
                NavigationRailItem(
                  selected = selected,
                  onClick = { navigateTopLevel(route) },
                  icon = {
                    Icon(
                      imageVector = if (selected) icons.first else icons.second,
                      contentDescription = label,
                    )
                  },
                  label = { Text(label) },
                  modifier = Modifier.testTag("rail_$route"),
                )
              }
            }
          }

          NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.weight(1f).fillMaxSize(),
          ) {
            composable(Routes.HOME) {
              HomeScreen(
                prefs = prefs,
                completedLevelsCount = overallStats.first,
                totalStars = overallStats.second,
                dailyStats = dailyStats,
                onPlayLevel = { lvl -> navController.navigate(Routes.playLevel(lvl)) },
                onOpenLevels = { navigateTopLevel(Routes.LEVELS) },
                onOpenDaily = { navigateTopLevel(Routes.DAILY) },
                onOpenSettings = { navigateTopLevel(Routes.SETTINGS) },
                onOpenEarnHints = ::openEarnHints,
              )
            }

            composable(Routes.LEVELS) {
              LevelsScreen(
                records = levelRecordsMap,
                tierBestTimes = tierBestTimes,
                highestUnlockedLevel = prefs.highestUnlockedLevel,
                hintBalance = prefs.hintBalance,
                onSelectLevel = { lvl -> navController.navigate(Routes.playLevel(lvl)) },
                onOpenEarnHints = ::openEarnHints,
              )
            }

            composable(Routes.DAILY) {
              DailyScreen(
                dailyStats = dailyStats,
                history = dailyHistory,
                hintBalance = prefs.hintBalance,
                onPlayDaily = { dateIso -> navController.navigate(Routes.playDaily(dateIso)) },
                onOpenEarnHints = ::openEarnHints,
              )
            }

            composable(Routes.SETTINGS) {
              val settingsVm: SettingsViewModel =
                viewModel(factory = SettingsViewModel.Factory(repository, appContext))
              SettingsScreen(viewModel = settingsVm)
            }

            composable(
              route = Routes.PLAY_LEVEL,
              arguments = listOf(navArgument("levelNumber") { type = NavType.IntType }),
            ) { entry ->
              val levelNumber = entry.arguments?.getInt("levelNumber") ?: 1
              val gameVm: GameViewModel =
                viewModel(factory = GameViewModel.Factory(repository, soundManager))
              LaunchedEffect(levelNumber) { gameVm.loadLevel(levelNumber) }
              GameScreen(
                viewModel = gameVm,
                onNavigateBack = { navController.popBackStack() },
                onOpenEarnHints = ::openEarnHints,
                isExternalModalOpen = showEarnHintsDialog,
              )
            }

            composable(
              route = Routes.PLAY_DAILY,
              arguments = listOf(navArgument("dateIso") { type = NavType.StringType }),
            ) { entry ->
              val dateIso = entry.arguments?.getString("dateIso") ?: CalendarUtils.todayIso()
              val gameVm: GameViewModel =
                viewModel(factory = GameViewModel.Factory(repository, soundManager))
              LaunchedEffect(dateIso) { gameVm.loadDailyChallenge(dateIso) }
              GameScreen(
                viewModel = gameVm,
                onNavigateBack = { navController.popBackStack() },
                onOpenEarnHints = ::openEarnHints,
                isExternalModalOpen = showEarnHintsDialog,
              )
            }

            composable(Routes.PLAY_SPRINT) {
              val gameVm: GameViewModel =
                viewModel(factory = GameViewModel.Factory(repository, soundManager))
              LaunchedEffect(Unit) { gameVm.loadHintSprint() }
              GameScreen(
                viewModel = gameVm,
                onNavigateBack = { navController.popBackStack() },
                onOpenEarnHints = ::openEarnHints,
                isExternalModalOpen = showEarnHintsDialog,
              )
            }
          }
        }
      }

      if (showEarnHintsDialog) {
        EarnHintsDialog(
          prefs = prefs,
          totalStars = overallStats.second,
          statusMessage = earnHintsStatusMessage,
          onClaimDailyFree = {
            coroutineScope.launch {
              val claimed = repository.claimDailyFreeHints()
              earnHintsStatusMessage =
                if (claimed) {
                  "+2 daily hints added!"
                } else {
                  "Daily supply already claimed today."
                }
            }
          },
          onPlaySprint = {
            showEarnHintsDialog = false
            earnHintsStatusMessage = null
            navController.navigate(Routes.PLAY_SPRINT) { launchSingleTop = true }
          },
          onDismiss = {
            showEarnHintsDialog = false
            earnHintsStatusMessage = null
          },
        )
      }
    }
  }
}
