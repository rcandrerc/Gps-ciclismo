package br.com.gpsciclismo.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.recording.RecStatus

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as GpsCiclismoApp
        handleLogin(intent)
        setContent {
            AppTheme {
                // Android 15 desenha atrás das barras do sistema: afasta o conteúdo delas.
                Surface(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val nav = rememberNavController()
                    val live by app.recorder.live.collectAsStateWithLifecycle()
                    // Tela sempre acesa durante o treino (se o celular estiver no guidão).
                    LaunchedEffect(live.status) {
                        if (live.status == RecStatus.IDLE) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    val start = remember { if (app.recorder.live.value.status == RecStatus.IDLE) "home" else "live" }
                    UpdatePrompt(enabled = live.status == RecStatus.IDLE)
                    val entry by nav.currentBackStackEntryAsState()
                    val route = entry?.destination?.route
                    Column(Modifier.fillMaxSize()) {
                    NavHost(nav, startDestination = start, modifier = Modifier.weight(1f)) {
                        composable("home") { Centered { HomeScreen(app, nav) } }
                        composable("profile") { Centered { ProfileScreen(app) { nav.popBackStack() } } }
                        composable("sensors") { Centered { SensorsScreen(app) { nav.popBackStack() } } }
                        composable("workouts") { Centered { WorkoutsScreen(app, nav) } }
                        composable(
                            "workout/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.LongType }),
                        ) { Centered { WorkoutEditorScreen(app, it.arguments?.getLong("id") ?: 0L) { nav.popBackStack() } } }
                        composable("calendar") { Centered(960.dp) { CalendarScreen(app, nav) } }
                        composable("live") { LiveRideScreen(app, nav) }
                        composable("history") { Centered { HistoryScreen(app, nav) } }
                        composable("reports") { Centered(960.dp) { ReportsScreen(app, nav) } }
                        composable("weights") { Centered { WeightHistoryScreen(app, nav) } }
                        composable(
                            "ride/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.LongType }),
                        ) { Centered(960.dp) { RideDetailScreen(app, it.arguments?.getLong("id") ?: 0L, onOpenRide = { rid -> nav.navigate("ride/$rid") }) { nav.popBackStack() } } }
                    }
                    // Barra de baixo só nas telas principais (some no treino e nas telas de detalhe).
                    if (route in MainTabs.map { it.route }) MainBottomBar(route) { r ->
                        nav.navigate(r) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    }
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLogin(intent)
    }

    /** Volta da página de login com Google: gpsciclismo://auth?rt=...&s=... */
    private fun handleLogin(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "gpsciclismo") return
        if (uri.host == "strava") { handleStrava(intent, uri); return }
        if (uri.host != "auth") return
        setIntent(Intent(intent).setData(null)) // não processa de novo ao girar a tela
        val app = application as GpsCiclismoApp
        lifecycleScope.launch {
            val err = app.cloud.completeGoogleLogin(uri)
            Toast.makeText(this@MainActivity, err ?: "Conectado! Sincronizando os treinos…", Toast.LENGTH_LONG).show()
        }
    }

    /** Volta da autorização do Strava: gpsciclismo://strava?code=...&state=... */
    private fun handleStrava(intent: Intent, uri: android.net.Uri) {
        setIntent(Intent(intent).setData(null))
        val app = application as GpsCiclismoApp
        lifecycleScope.launch {
            val err = app.strava.completeAuth(uri)
            Toast.makeText(this@MainActivity, err ?: "Strava conectado! Os próximos treinos sobem sozinhos.", Toast.LENGTH_LONG).show()
        }
    }
}
