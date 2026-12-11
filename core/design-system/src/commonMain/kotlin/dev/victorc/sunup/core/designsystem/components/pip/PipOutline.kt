package dev.victorc.sunup.core.designsystem.components.pip

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One vertex of a Rive points path. */
internal sealed interface Vertex {
    val x: Float
    val y: Float

    /** A sharp corner, or rounded by [radius] (Rive's StraightVertex). */
    data class Corner(override val x: Float, override val y: Float, val radius: Float = 0f) : Vertex

    /** A smooth point with mirrored handles (Rive's CubicMirroredVertex). */
    data class Smooth(override val x: Float, override val y: Float, val turn: Float, val handle: Float) : Vertex
}

internal fun corner(x: Float, y: Float, radius: Float = 0f): Vertex = Vertex.Corner(x, y, radius)

internal fun smooth(x: Float, y: Float, turn: Float, handle: Float): Vertex = Vertex.Smooth(x, y, turn, handle)

/** A Rive points path: [closed] or open, built into a Compose [Path] once. */
internal class Outline(val closed: Boolean, vararg vertices: Vertex) {
    val vertices: List<Vertex> = vertices.toList()

    val path: Path by lazy { buildPath() }

    /** A point on the path and the handles that leave and arrive at it. */
    private class Anchor(val at: Offset, val handleIn: Offset, val handleOut: Offset)

    private fun buildPath(): Path {
        val anchors = anchors()
        val path = Path()
        path.moveTo(anchors[0].at.x, anchors[0].at.y)
        val count = if (closed) anchors.size else anchors.size - 1
        for (i in 0 until count) {
            val a = anchors[i]
            val b = anchors[(i + 1) % anchors.size]
            path.cubicTo(a.handleOut.x, a.handleOut.y, b.handleIn.x, b.handleIn.y, b.at.x, b.at.y)
        }
        if (closed) path.close()
        return path
    }

    /**
     * Each vertex becomes one anchor, or two for a rounded corner: the corner is cut back
     * along both edges by the radius (at most half of either edge, as Rive does) and joined
     * by a curve whose handles point at the corner.
     */
    private fun anchors(): List<Anchor> {
        val n = vertices.size
        fun handleOut(v: Vertex): Offset = when (v) {
            is Vertex.Smooth -> Offset(v.x + v.handle * cos(v.turn), v.y + v.handle * sin(v.turn))
            is Vertex.Corner -> Offset(v.x, v.y)
        }
        fun handleIn(v: Vertex): Offset = when (v) {
            is Vertex.Smooth -> Offset(v.x - v.handle * cos(v.turn), v.y - v.handle * sin(v.turn))
            is Vertex.Corner -> Offset(v.x, v.y)
        }
        val out = mutableListOf<Anchor>()
        for (i in 0 until n) {
            val v = vertices[i]
            val at = Offset(v.x, v.y)
            val hasNeighbours = closed || (i > 0 && i < n - 1)
            if (v is Vertex.Corner && v.radius > 0f && hasNeighbours) {
                val before = handleOut(vertices[(i - 1 + n) % n])
                val after = handleIn(vertices[(i + 1) % n])
                val toBefore = before - at
                val toAfter = after - at
                val lenBefore = toBefore.length()
                val lenAfter = toAfter.length()
                if (lenBefore > 0f && lenAfter > 0f) {
                    val r = min(v.radius, min(lenBefore / 2f, lenAfter / 2f))
                    val start = at + toBefore * (r / lenBefore)
                    val end = at + toAfter * (r / lenAfter)
                    val pull = 0.5523f
                    out += Anchor(start, start, start + (at - start) * pull)
                    out += Anchor(end, end + (at - end) * pull, end)
                    continue
                }
            }
            out += Anchor(at, handleIn(v), handleOut(v))
        }
        return out
    }
}

private fun Offset.length(): Float = sqrt(x * x + y * y)
