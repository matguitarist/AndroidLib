package io.github.matguitarist.androidlib.glass

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.min

/** A shape that can report its corner radius in pixels so [GlassPlatter] bends along the same curve. */
interface HasCornerRadius {
    fun cornerPx(size: Size, density: Density): Float
}

/**
 * A rounded rectangle with Apple-style continuous (squircle) corners: the curve starts 1.528 × radius from each corner
 * and eases in, with no visible joint where the straight edge meets the arc.
 */
class ContinuousRoundedShape(private val radiusFraction: Float) : Shape, HasCornerRadius {
    override fun cornerPx(size: Size, density: Density): Float = min(size.width, size.height) * radiusFraction

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(continuousPath(size.width, size.height, min(size.width, size.height) * radiusFraction))
}

/** Continuous corners of a fixed [radius] at any size. */
class ContinuousCornerShape(private val radius: Dp) : Shape, HasCornerRadius {
    override fun cornerPx(size: Size, density: Density): Float = with(density) { radius.toPx() }

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(continuousPath(size.width, size.height, with(density) { radius.toPx() }))
}

/** The continuous rounded rect as a Path, with corner radius [radius], limited so corners never overlap. */
fun continuousPath(w: Float, h: Float, radius: Float): Path {
    val r = min(radius, min(w, h) / 2f / EXTENT)
    val p = Path()
    p.moveTo(EXTENT * r, 0f)
    p.lineTo(w - EXTENT * r, 0f)
    p.cubicTo(w - 1.08849323f * r, 0f, w - 0.86840689f * r, 0.02221656f * r, w - 0.66993427f * r, 0.06549600f * r)
    p.lineTo(w - 0.63149399f * r, 0.07491100f * r)
    p.cubicTo(w - 0.37282392f * r, 0.16905899f * r, w - 0.16905899f * r, 0.37282392f * r, w - 0.07491100f * r, 0.63149399f * r)
    p.lineTo(w - 0.06549600f * r, 0.66993427f * r)
    p.cubicTo(w - 0.02221656f * r, 0.86840689f * r, w, 1.08849323f * r, w, EXTENT * r)
    p.lineTo(w, h - EXTENT * r)
    p.cubicTo(w, h - 1.08849323f * r, w - 0.02221656f * r, h - 0.86840689f * r, w - 0.06549600f * r, h - 0.66993427f * r)
    p.lineTo(w - 0.07491100f * r, h - 0.63149399f * r)
    p.cubicTo(w - 0.16905899f * r, h - 0.37282392f * r, w - 0.37282392f * r, h - 0.16905899f * r, w - 0.63149399f * r, h - 0.07491100f * r)
    p.lineTo(w - 0.66993427f * r, h - 0.06549600f * r)
    p.cubicTo(w - 0.86840689f * r, h - 0.02221656f * r, w - 1.08849323f * r, h, w - EXTENT * r, h)
    p.lineTo(EXTENT * r, h)
    p.cubicTo(1.08849323f * r, h, 0.86840689f * r, h - 0.02221656f * r, 0.66993427f * r, h - 0.06549600f * r)
    p.lineTo(0.63149399f * r, h - 0.07491100f * r)
    p.cubicTo(0.37282392f * r, h - 0.16905899f * r, 0.16905899f * r, h - 0.37282392f * r, 0.07491100f * r, h - 0.63149399f * r)
    p.lineTo(0.06549600f * r, h - 0.66993427f * r)
    p.cubicTo(0.02221656f * r, h - 0.86840689f * r, 0f, h - 1.08849323f * r, 0f, h - EXTENT * r)
    p.lineTo(0f, EXTENT * r)
    p.cubicTo(0f, 1.08849323f * r, 0.02221656f * r, 0.86840689f * r, 0.06549600f * r, 0.66993427f * r)
    p.lineTo(0.07491100f * r, 0.63149399f * r)
    p.cubicTo(0.16905899f * r, 0.37282392f * r, 0.37282392f * r, 0.16905899f * r, 0.63149399f * r, 0.07491100f * r)
    p.lineTo(0.66993427f * r, 0.06549600f * r)
    p.cubicTo(0.86840689f * r, 0.02221656f * r, 1.08849323f * r, 0f, EXTENT * r, 0f)
    p.close()
    return p
}

/** How far from a corner the continuous curve starts, in radii. */
const val EXTENT = 1.52866483f
