package kz.siva.app.platform

import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.savedstate.read

/** Nav argument as String, portable across Android (Bundle) and iOS (SavedState). */
fun NavBackStackEntry.argString(key: String): String? = arguments?.read { getStringOrNull(key) }

/** Exposes Compose test tags as Android resource ids (uiautomator); no-op on iOS. */
expect fun Modifier.testTagsAsResourceIdCompat(): Modifier
