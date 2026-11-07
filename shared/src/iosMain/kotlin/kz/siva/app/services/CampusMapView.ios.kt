package kz.siva.app.services

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kz.siva.app.core.tr
import kz.siva.app.ui.theme.Siva

/** phase 3: MapLibre iOS (UIKitView). Until then the list below the map gives directions via Google Maps. */
@Composable
actual fun CampusMapView(pins: List<MapPin>, selected: String?, onPick: (String) -> Unit, modifier: Modifier) {
    Box(modifier.background(Siva.c.surface2), contentAlignment = Alignment.Center) {
        Text(tr("Карта iOS-та кейін қосылады", "Карта на iOS появится позже", "The map comes to iOS later"), color = Siva.c.muted)
    }
}
