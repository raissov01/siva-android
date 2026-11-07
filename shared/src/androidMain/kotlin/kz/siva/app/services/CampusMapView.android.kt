package kz.siva.app.services

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kz.siva.app.ui.theme.Siva
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val STYLE = "https://tiles.openfreemap.org/styles/liberty"

@Composable
actual fun CampusMapView(pins: List<MapPin>, selected: String?, onPick: (String) -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pick by rememberUpdatedState(onPick)
    val c = Siva.c
    val primary = c.primary.toArgb(); val dorm = c.ink[0].toArgb(); val other = c.ink[3].toArgb(); val white = android.graphics.Color.WHITE
    val mapView = remember { MapLibre.getInstance(ctx); MapView(ctx).apply { onCreate(null) } }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart(); Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause(); Lifecycle.Event.ON_STOP -> mapView.onStop(); else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); mapView.onDestroy() }
    }
    fun features() = FeatureCollection.fromFeatures(pins.map { p ->
        Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
            addStringProperty("id", p.id); addStringProperty("label", p.label); addStringProperty("kind", p.kind); addBooleanProperty("sel", p.id == selected)
        }
    })
    val holder = remember { arrayOfNulls<GeoJsonSource>(1) }
    val latest = rememberUpdatedState(features())
    remember(mapView) {
        mapView.getMapAsync { map ->
            map.cameraPosition = CameraPosition.Builder().target(LatLng(Campus.CENTER_LAT, Campus.CENTER_LON)).zoom(15.3).build()
            map.setStyle(STYLE) { st ->
                val src = GeoJsonSource("pins", latest.value)
                st.addSource(src)
                holder[0] = src
                st.addLayer(CircleLayer("pin", "pins").withProperties(
                    PropertyFactory.circleColor(Expression.match(Expression.get("kind"), Expression.color(other),
                        Expression.stop("study", Expression.color(primary)), Expression.stop("dorm", Expression.color(dorm)))),
                    PropertyFactory.circleRadius(Expression.switchCase(Expression.get("sel"), Expression.literal(14f), Expression.literal(11f))),
                    PropertyFactory.circleStrokeWidth(2f), PropertyFactory.circleStrokeColor(white),
                ))
                st.addLayer(SymbolLayer("pin-label", "pins").withProperties(
                    PropertyFactory.textField(Expression.get("label")), PropertyFactory.textColor(white), PropertyFactory.textSize(11f),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true),
                ))
                map.addOnMapClickListener { ll ->
                    val f = map.queryRenderedFeatures(map.projection.toScreenLocation(ll), "pin").firstOrNull()
                    f?.getStringProperty("id")?.let { pick(it) }
                    f != null
                }
            }
        }
        true
    }
    AndroidView({ mapView }, modifier) { holder[0]?.setGeoJson(latest.value) }
}
