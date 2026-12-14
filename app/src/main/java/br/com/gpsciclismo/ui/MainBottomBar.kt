package br.com.gpsciclismo.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

data class MainTab(val route: String, val label: String, val icon: ImageVector)

/** As telas principais, sempre a um toque pela barra de baixo. */
val MainTabs = listOf(
    MainTab("home", "Início", Icons.Filled.Home),
    MainTab("workouts", "Treinos", Icons.Filled.FitnessCenter),
    MainTab("history", "Histórico", Icons.Filled.History),
    MainTab("reports", "Relatórios", Icons.Filled.Insights),
    MainTab("profile", "Perfil", Icons.Filled.Person),
)

@Composable
fun MainBottomBar(current: String?, onSelect: (String) -> Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets(0, 0, 0, 0), // as barras do sistema já são tratadas na raiz
    ) {
        MainTabs.forEach { t ->
            NavigationBarItem(
                selected = current == t.route,
                onClick = { if (current != t.route) onSelect(t.route) },
                icon = { Icon(t.icon, t.label) },
                label = { Text(t.label) },
            )
        }
    }
}
