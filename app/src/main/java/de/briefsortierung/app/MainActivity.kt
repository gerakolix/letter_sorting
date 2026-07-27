package de.briefsortierung.app

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.briefsortierung.app.ui.theme.BriefsortierungTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 15 draws every app edge to edge whether it opts in or not, and silently
        // ignores the status-bar colour set in the theme. Opting in explicitly means the insets
        // are reported correctly here instead of headers sliding under the clock; AppRoot then
        // paints the status-bar strip to match whichever screen is showing.
        // The app always opens on the teal start screen, so ask for light status-bar icons up
        // front rather than letting the first frames follow the system dark-mode setting.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)

        // The phone spends long stretches lying on the table while the user writes room numbers
        // on envelopes. Letting it sleep mid-pile would mean unlocking it for every letter.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            BriefsortierungTheme {
                AppRoot()
            }
        }
    }
}
