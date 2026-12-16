package ch.pedro.myteatimer.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import ch.pedro.myteatimer.R

/** Titelleiste: Zahnrad zu den Einstellungen bzw. Zurück-Pfeil in den Einstellungen. */
@Composable
fun AppTopBar(showSettings: Boolean, onOpenSettings: () -> Unit, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(if (showSettings) "Einstellungen" else stringResource(R.string.app_name)) },
        navigationIcon = {
            if (showSettings) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Zurück")
                }
            }
        },
        actions = {
            if (!showSettings) {
                IconButton(onClick = onOpenSettings) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = "Einstellungen")
                }
            }
        }
    )
}
