package live.squidcloud.app.screens.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.screens.V6Color
import live.squidcloud.app.screens.authText
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private data class Vec3(val x: Float, val y: Float, val z: Float)
private data class Model(val vertices: List<Vec3>, val edges: List<Pair<Int, Int>>, val triangles: Int)

/**
 * Wireframe viewer for formats we can decode on-device without a GPU
 * dependency: OBJ, ASCII/binary STL and PLY. Drag rotates, pinch zooms.
 * GLTF/GLB still open here and report their container; a full mesh decode is
 * left to an external 3D app through the shared viewer intent.
 */
@Composable
internal fun ModelStage(bytes: ByteArray, file: FileItem, font: FontFamily) {
    val model = remember(file.id, bytes.contentHashCode()) { parseModel(bytes, file.name) }
    var yaw by remember { mutableFloatStateOf(-0.55f) }
    var pitch by remember { mutableFloatStateOf(0.35f) }
    var zoom by remember { mutableFloatStateOf(1f) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF080A08))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    yaw += pan.x * 0.012f
                    pitch = (pitch + pan.y * 0.012f).coerceIn(-1.45f, 1.45f)
                    zoom = (zoom * gestureZoom).coerceIn(0.35f, 4.5f)
                }
            }
    ) {
        if (model == null) {
            Column(
                Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PebbleFileIcon(file.name, 64.dp)
                Text(
                    "3D preview for ${file.name.substringAfterLast('.', "").uppercase()}",
                    style = authText(font, 16, bold = true),
                    color = V6Color.Ink
                )
                Text(
                    if (file.name.substringAfterLast('.', "").lowercase() in setOf("gltf", "glb")) {
                        "GLTF/GLB scene detected. Share it to a dedicated 3D viewer for the full mesh."
                    } else {
                        "This model container is not decodable on-device yet."
                    },
                    style = authText(font, 12),
                    color = V6Color.Mute
                )
            }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val scale = minOf(size.width, size.height) * 0.38f * zoom
                val cyaw = cos(yaw)
                val syaw = sin(yaw)
                val cp = cos(pitch)
                val sp = sin(pitch)
                fun project(v: Vec3): Offset {
                    val x1 = v.x * cyaw - v.z * syaw
                    val z1 = v.x * syaw + v.z * cyaw
                    val y1 = v.y * cp - z1 * sp
                    val z2 = v.y * sp + z1 * cp
                    val perspective = 1f / (1.9f - z2 * 0.22f)
                    return Offset(cx + x1 * scale * perspective, cy - y1 * scale * perspective)
                }
                val points = model.vertices.map { project(it) }
                for ((a, b) in model.edges) {
                    if (a !in points.indices || b !in points.indices) continue
                    drawLine(
                        color = V6Color.Sage.copy(alpha = 0.72f),
                        start = points[a],
                        end = points[b],
                        strokeWidth = 1.35.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            Column(
                Modifier.align(Alignment.BottomStart).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "${model.vertices.size} vertices · ${model.triangles} faces",
                    style = authText(font, 11, bold = true),
                    color = V6Color.Sage
                )
                Text("Drag to rotate · pinch to zoom", style = authText(font, 10), color = V6Color.Mute)
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(18.dp)
                    .size(38.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Text("3D", style = authText(font, 9, bold = true), color = V6Color.Sage)
            }
        }
    }
}

private fun parseModel(bytes: ByteArray, name: String): Model? = when (name.substringAfterLast('.', "").lowercase()) {
    "obj" -> parseObj(bytes.decodeToString())
    "stl" -> parseStl(bytes)
    "ply" -> parsePly(bytes.decodeToString())
    else -> null
}

private fun normalized(points: List<Vec3>, edges: List<Pair<Int, Int>>, triangles: Int): Model? {
    if (points.isEmpty()) return null
    val maxAbs = points.maxOfOrNull { max(max(it.x, it.y), it.z).coerceAtLeast(0.0001f) } ?: return null
    return Model(points.map { Vec3(it.x / maxAbs, it.y / maxAbs, it.z / maxAbs) }, edges, triangles)
}

private fun parseObj(text: String): Model? {
    val vertices = mutableListOf<Vec3>()
    val edges = mutableListOf<Pair<Int, Int>>()
    for (line in text.lineSequence()) {
        val bits = line.trim().split(Regex("\\s+"))
        when {
            bits.size >= 4 && bits[0] == "v" -> {
                val x = bits[1].toFloatOrNull() ?: continue
                val y = bits[2].toFloatOrNull() ?: continue
                val z = bits[3].toFloatOrNull() ?: continue
                vertices += Vec3(x, y, z)
            }
            bits.size >= 4 && bits[0] == "f" -> {
                val idx = bits.drop(1).mapNotNull { it.substringBefore('/').toIntOrNull()?.minus(1) }
                for (i in idx.indices) edges += idx[i] to idx[(i + 1) % idx.size]
            }
        }
    }
    return normalized(vertices, edges, edges.size / 3)
}

private fun parseStl(bytes: ByteArray): Model? {
    val ascii = runCatching { bytes.decodeToString() }.getOrNull()
    if (ascii != null && ascii.trimStart().startsWith("solid") && ascii.contains("vertex")) {
        val points = mutableListOf<Vec3>()
        for (line in ascii.lineSequence()) {
            val b = line.trim().split(Regex("\\s+"))
            if (b.size >= 4 && b[0] == "vertex") {
                val x = b[1].toFloatOrNull() ?: continue
                val y = b[2].toFloatOrNull() ?: continue
                val z = b[3].toFloatOrNull() ?: continue
                points += Vec3(x, y, z)
            }
        }
        val edges = mutableListOf<Pair<Int, Int>>()
        for (i in 0 until points.size / 3) {
            edges += i * 3 to i * 3 + 1
            edges += i * 3 + 1 to i * 3 + 2
            edges += i * 3 + 2 to i * 3
        }
        return normalized(points, edges, points.size / 3)
    }
    if (bytes.size < 84) return null
    fun u32(off: Int): Int = (bytes[off].toInt() and 0xFF) or
        ((bytes[off + 1].toInt() and 0xFF) shl 8) or
        ((bytes[off + 2].toInt() and 0xFF) shl 16) or
        ((bytes[off + 3].toInt() and 0xFF) shl 24)
    fun f32(off: Int): Float = Float.fromBits(u32(off))
    val count = u32(80).coerceIn(0, 200_000)
    if (bytes.size < 84 + count * 50) return null
    val points = ArrayList<Vec3>(count * 3)
    val edges = ArrayList<Pair<Int, Int>>(count * 3)
    for (i in 0 until count) {
        val base = 84 + i * 50 + 12
        for (v in 0 until 3) {
            val o = base + v * 12
            points += Vec3(f32(o), f32(o + 4), f32(o + 8))
        }
        edges += i * 3 to i * 3 + 1
        edges += i * 3 + 1 to i * 3 + 2
        edges += i * 3 + 2 to i * 3
    }
    return normalized(points, edges, count)
}

private fun parsePly(text: String): Model? {
    val points = mutableListOf<Vec3>()
    var inVertex = false
    for (line in text.lineSequence()) {
        val b = line.trim().split(Regex("\\s+"))
        if (b.firstOrNull() == "element" && b.size > 1) inVertex = b[1] == "vertex"
        if (inVertex && b.size >= 3 && b[0].toFloatOrNull() != null) {
            val x = b[0].toFloatOrNull() ?: continue
            val y = b[1].toFloatOrNull() ?: continue
            val z = b.getOrNull(2)?.toFloatOrNull() ?: 0f
            points += Vec3(x, y, z)
        }
    }
    return normalized(points, emptyList(), 0)
}
