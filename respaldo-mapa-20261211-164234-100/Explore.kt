package mx.edu.itvo.alertavecinal.presentation

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import mx.edu.itvo.alertavecinal.BuildConfig
import mx.edu.itvo.alertavecinal.domain.*
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker as OsmMarker
import org.osmdroid.views.overlay.Polygon
import java.io.File
import kotlin.math.cos

private val categoryColors = listOf(Color(0xFFC25821), Color(0xFF8752BC), Color(0xFF1675BA), Color(0xFF25815B), Color(0xFF52616F))
private fun statusColor(status: Status) = when (status) {
    Status.PENDING -> Color(0xFFFFB83D)
    Status.REVIEW -> Color(0xFF64B5F6)
    Status.RESOLVED -> Color(0xFF64D89C)
}
private fun mapZoom(radius: Int) = when {
    radius <= 2 -> 14.0
    radius <= 5 -> 13.0
    radius <= 10 -> 12.0
    radius <= 20 -> 11.0
    else -> 10.0
}

@Composable
internal fun Explore(
    prefs: UserPreferences,
    reports: List<IncidentReport>,
    online: Boolean,
    busy: Boolean,
    locate: () -> Unit,
    open: (IncidentReport) -> Unit
) {
    val center = prefs.lastLocation
    var proximity by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Explorar mi zona", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("${reports.size} reportes · ${prefs.radiusKm} km", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = locate, enabled = !busy) { Text("Mi ubicación") }
        }
        if (center == null) {
            Card(Modifier.fillMaxWidth()) {
                Text("Pulsa Mi ubicación y concede el permiso GPS para ver tu zona y los reportes cercanos.",
                    Modifier.padding(16.dp))
            }
            return@Column
        }
        val street = online && !proximity
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (street) "Mapa de calles" else "Mapa de proximidad", style = MaterialTheme.typography.labelLarge)
            if (online) TextButton(onClick = { proximity = !proximity }) {
                Text(if (proximity) "Ver calles" else "Ver proximidad")
            } else Text("Sin internet", style = MaterialTheme.typography.labelSmall)
        }
        Surface(Modifier.fillMaxWidth().weight(1.35f).clip(RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp), tonalElevation = 2.dp) {
            when {
                street && BuildConfig.MAPS_ENABLED -> StreetMap(center, prefs.radiusKm, reports, open)
                street -> OsmStreetMap(center, prefs.radiusKm, reports, open)
                else -> OfflineMap(center, prefs.radiusKm, reports, open)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Status.entries.forEach { status ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(9.dp).background(statusColor(status), CircleShape))
                    Text(status.label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text("Incidencias cercanas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (reports.isEmpty()) item {
                Text("No hay reportes para estos filtros.", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
            items(reports, key = { it.id }) { report ->
                Card(onClick = { open(report) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(36.dp).background(categoryColors[report.category.ordinal], CircleShape)
                            .border(3.dp, statusColor(report.status), CircleShape), contentAlignment = Alignment.Center) {
                            Text(report.category.label.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(report.title, style = MaterialTheme.typography.titleMedium)
                            Text("${report.category.label} · ${report.status.label}", style = MaterialTheme.typography.bodySmall)
                            if (report.waitingToSync) Text("Pendiente de sincronizar", style = MaterialTheme.typography.labelSmall)
                        }
                        Text(String.format(java.util.Locale.US, "%.1f km", center.distanceKm(report.location)),
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

// Genera los mismos marcadores para ambos proveedores sin depender del tema del mapa.
private fun markerBitmap(density: Float, category: Color, ring: Color, label: String): Bitmap {
    val size = (38 * density).toInt().coerceAtLeast(38)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val r = size / 2f
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(r, r, r - 1f, paint)
    paint.color = ring.toArgb()
    canvas.drawCircle(r, r, r * .88f, paint)
    paint.color = category.toArgb()
    canvas.drawCircle(r, r, r * .69f, paint)
    paint.color = android.graphics.Color.WHITE
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = r * .95f
    paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
    canvas.drawText(label, r, r - (paint.ascent() + paint.descent()) / 2, paint)
    return bitmap
}

@Composable
private fun StreetMap(center: Coordinates, radius: Int, reports: List<IncidentReport>, open: (IncidentReport) -> Unit) {
    val point = LatLng(center.latitude, center.longitude)
    val zoom = mapZoom(radius).toFloat()
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val cameraState = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(point, zoom) }
    var loaded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        GoogleMap(Modifier.matchParentSize(), cameraPositionState = cameraState,
            uiSettings = MapUiSettings(zoomControlsEnabled = true, mapToolbarEnabled = false), onMapLoaded = { loaded = true }) {
            Circle(center = point, radius = radius * 1000.0, strokeColor = Color(0xFF1485D0),
                fillColor = Color(0x221485D0), strokeWidth = 3f)
            key(point) {
                Marker(state = rememberMarkerState(position = point), title = "Tu ubicación",
                    icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
            }
            reports.forEach { report ->
                key(report.id, report.location) {
                    val icon = remember(report.category, report.status, density) {
                        BitmapDescriptorFactory.fromBitmap(markerBitmap(density, categoryColors[report.category.ordinal],
                            statusColor(report.status), report.category.label.take(1)))
                    }
                    Marker(state = rememberMarkerState(position = LatLng(report.location.latitude, report.location.longitude)),
                        title = report.title, snippet = "${report.category.label} · ${report.status.label}",
                        icon = icon, anchor = Offset(.5f, .5f), onClick = { open(report); true })
                }
            }
        }
        SmallFloatingActionButton(onClick = { cameraState.move(CameraUpdateFactory.newLatLngZoom(point, zoom)) },
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) { Text("◎", style = MaterialTheme.typography.titleLarge) }
    }
    LaunchedEffect(point, zoom, loaded) {
        if (loaded) cameraState.move(CameraUpdateFactory.newLatLngZoom(point, zoom))
    }
}

@Composable
private fun OsmStreetMap(center: Coordinates, radius: Int, reports: List<IncidentReport>, open: (IncidentReport) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val uriHandler = LocalUriHandler.current
    val currentOpen by rememberUpdatedState(open)
    val map = remember(context) {
        val config = Configuration.getInstance()
        val base = File(context.filesDir, "osmdroid").apply { mkdirs() }
        config.osmdroidBasePath = base
        config.osmdroidTileCache = File(base, "tiles").apply { mkdirs() }
        config.userAgentValue = "AlertaVecinal-ITVO/${BuildConfig.VERSION_NAME} (${context.packageName})"
        MapView(context).apply {
            setTileSource(XYTileSource("OpenStreetMap", 0, 19, 256, ".png", arrayOf("https://tile.openstreetmap.org/")))
            setMultiTouchControls(true)
            setBuiltInZoomControls(false)
            setMinZoomLevel(3.0)
            setMaxZoomLevel(19.0)
            controller.setZoom(mapZoom(radius))
            controller.setCenter(GeoPoint(center.latitude, center.longitude))
        }
    }
    DisposableEffect(lifecycle, map) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            map.onPause()
            // MapView libera sus recursos al retirarse de la ventana.
        }
    }
    val point = GeoPoint(center.latitude, center.longitude)
    LaunchedEffect(map, center, radius) {
        map.controller.setZoom(mapZoom(radius))
        map.controller.setCenter(point)
    }
    LaunchedEffect(map, center, radius, reports) {
        map.overlays.clear()
        val coverage = Polygon(map).apply {
            points = Polygon.pointsAsCircle(point, radius * 1000.0)
            fillPaint.color = 0x221485D0
            outlinePaint.color = 0xAA1485D0.toInt()
            outlinePaint.strokeWidth = 2f * context.resources.displayMetrics.density
            setOnClickListener { _, _, _ -> false }
        }
        map.overlays.add(coverage)
        fun addMarker(coordinates: Coordinates, titleText: String, label: String, fill: Color, ring: Color, action: (() -> Unit)?) {
            val marker = OsmMarker(map).apply {
                position = GeoPoint(coordinates.latitude, coordinates.longitude)
                title = titleText
                icon = BitmapDrawable(context.resources, markerBitmap(context.resources.displayMetrics.density, fill, ring, label))
                setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_CENTER)
                setOnMarkerClickListener { _, _ -> action?.invoke(); true }
            }
            map.overlays.add(marker)
        }
        addMarker(center, "Tu ubicación", "•", Color(0xFF147BD1), Color.White, null)
        reports.forEach { report ->
            addMarker(report.location, report.title, report.category.label.take(1), categoryColors[report.category.ordinal],
                statusColor(report.status)) { currentOpen(report) }
        }
        map.invalidate()
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { map }, modifier = Modifier.matchParentSize())
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallFloatingActionButton(onClick = { map.controller.setZoom(mapZoom(radius)); map.controller.animateTo(point) }) { Text("◎", style = MaterialTheme.typography.titleLarge) }
            SmallFloatingActionButton(onClick = { map.controller.zoomIn() }) { Text("+", style = MaterialTheme.typography.titleLarge) }
            SmallFloatingActionButton(onClick = { map.controller.zoomOut() }) { Text("−", style = MaterialTheme.typography.titleLarge) }
        }
        Surface(Modifier.align(Alignment.BottomStart).padding(5.dp)
            .clickable { uriHandler.openUri("https://www.openstreetmap.org/copyright") },
            color = MaterialTheme.colorScheme.surface.copy(alpha = .95f), shape = RoundedCornerShape(5.dp)) {
            Text("© OpenStreetMap contributors", Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun OfflineMap(center: Coordinates, radius: Int, reports: List<IncidentReport>, open: (IncidentReport) -> Unit) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceVariant
    BoxWithConstraints(Modifier.fillMaxSize().background(surface).padding(8.dp)) {
        val side = minOf(maxWidth, maxHeight) - 20.dp
        val markerSize = 30.dp
        val usable = (side - markerSize).coerceAtLeast(0.dp)
        Canvas(Modifier.matchParentSize()) {
            val r = usable.toPx() / 2f
            if (r > 0f) {
                for (fraction in listOf(.33f, .66f, 1f)) drawCircle(grid, r * fraction, style = Stroke(1.dp.toPx()))
                drawLine(grid, Offset(this.center.x, this.center.y-r), Offset(this.center.x, this.center.y+r))
                drawLine(grid, Offset(this.center.x-r, this.center.y), Offset(this.center.x+r, this.center.y))
            }
            drawCircle(Color.White, 10.dp.toPx())
            drawCircle(Color(0xFF147BD1), 7.dp.toPx())
        }
        reports.forEach { report ->
            val wrapped = (report.location.longitude - center.longitude + 540) % 360 - 180
            val east = wrapped * 111.2 * cos(Math.toRadians(center.latitude))
            val north = (report.location.latitude - center.latitude) * 111.2
            val safeRadius = radius.coerceAtLeast(1)
            val x = (east / safeRadius).coerceIn(-1.0, 1.0).toFloat()
            val y = (-north / safeRadius).coerceIn(-1.0, 1.0).toFloat()
            Box(Modifier.align(Alignment.Center).offset(usable * (x / 2), usable * (y / 2))
                .size(markerSize).background(categoryColors[report.category.ordinal], CircleShape)
                .border(3.dp, statusColor(report.status), CircleShape)
                .semantics { contentDescription = "${report.title}, ${report.status.label}" }
                .clickable { open(report) }, contentAlignment = Alignment.Center) {
                Text(report.category.label.take(1), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Text("N ↑", Modifier.align(Alignment.TopStart), color = primary, fontWeight = FontWeight.Bold)
        Text("● Tu ubicación · $radius km", Modifier.align(Alignment.BottomStart), style = MaterialTheme.typography.labelSmall)
    }
}
