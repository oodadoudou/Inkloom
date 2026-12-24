package app.inkloom.engine.v5.tools

import kotlin.math.*

enum class SelectionTransformMode {
    FREEFORM, UNIFORM,
    /** Scale up/Scale down: handles only scale; dragging outside does not turn. */
    SCALE,
    /** Rotate: every handle turns the image round the reference point. */
    ROTATE,
    /** Free transform: each corner moves freely. */
    DISTORT,
    /** Distort: a corner moves along one of its edges, a side handle slides its edge along itself. */
    EDGE_DISTORT,
    SKEW,
    /** Perspective: a corner dragged along an edge moves the corner across that edge the other way. */
    PERSPECTIVE,
    /** Mesh: the picture passes through every point. */
    WARP, PUPPET,
    /** Lattice: the points form a control net that only pulls the picture toward them. */
    LATTICE;

    /** Modes whose handles are the points of a mesh. */
    val meshHandles: Boolean get() = this == WARP || this == LATTICE || this == PUPPET

    /** Modes whose handles are the four corners of a quad rather than the box. */
    val cornerHandles: Boolean get() = this == DISTORT || this == EDGE_DISTORT || this == SKEW || this == PERSPECTIVE
}

enum class SelectionAlignment { LEFT, HORIZONTAL_CENTER, RIGHT, TOP, VERTICAL_CENTER, BOTTOM }

enum class SelectionTransformNode(val x: Float, val y: Float) {
    TOP_LEFT(0f, 0f), TOP(.5f, 0f), TOP_RIGHT(1f, 0f), RIGHT(1f, .5f),
    BOTTOM_RIGHT(1f, 1f), BOTTOM(.5f, 1f), BOTTOM_LEFT(0f, 1f), LEFT(0f, .5f),
    ROTATE(.5f, 0f), MOVE(.5f, .5f),
}

/** Oriented bounds in native raster pixels, retained across every gesture in one transform. */
data class SelectionTransformPose(
    val centerX: Float, val centerY: Float, val width: Float, val height: Float,
    val angle: Float = 0f, val flippedX: Boolean = false, val flippedY: Boolean = false,
    val corners: List<Pair<Float, Float>>? = null,
    val mesh: List<Pair<Float, Float>>? = null,
    val meshColumns: Int = 4,
    val meshRows: Int = 4,
    val meshSurface: SelectionMeshSurface = SelectionMeshSurface.THROUGH,
) {
    init {
        require(listOf(centerX, centerY, width, height, angle).all(Float::isFinite))
        require(width > 0 && height > 0)
        require(meshColumns in 3..MAX_MESH_NODES && meshRows in 3..MAX_MESH_NODES)
        require(mesh == null || mesh.size == meshColumns * meshRows)
    }

    fun point(x: Float, y: Float): Pair<Float, Float> {
        val delta = rotate((x - .5f) * width, (y - .5f) * height, angle)
        return centerX + delta.first to centerY + delta.second
    }

    /** Whether the point ([x], [y]) lies inside the box (or its quad or mesh outline). */
    fun contains(x: Float, y: Float): Boolean {
        val outline = mesh?.let { m ->
            (0 until meshColumns).map { m[it] } + (1 until meshRows).map { m[it * meshColumns + meshColumns - 1] } +
                (meshColumns - 2 downTo 0).map { m[(meshRows - 1) * meshColumns + it] } + (meshRows - 2 downTo 1).map { m[it * meshColumns] }
        } ?: corners ?: return frameContains(x, y)
        var inside = false
        var j = outline.lastIndex
        for (i in outline.indices) {
            val (xi, yi) = outline[i]; val (xj, yj) = outline[j]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** Whether the point ([x], [y]) lies inside the turned box, whatever shape the picture in it has. */
    fun frameContains(x: Float, y: Float): Boolean {
        val local = rotate(x - centerX, y - centerY, -angle)
        return abs(local.first) <= width / 2f && abs(local.second) <= height / 2f
    }

    /**
     * The same picture in a box turned to [degrees], drawn close round it: scaling then goes along the
     * box's new sides, so a shape that lies at an angle keeps its right angles.
     */
    fun withFrameAngle(degrees: Float): SelectionTransformPose {
        val picture = mesh ?: sourceCorners()
        val turned = picture.map { (x, y) -> rotate(x, y, -degrees) }
        val left = turned.minOf { it.first }; val right = turned.maxOf { it.first }
        val top = turned.minOf { it.second }; val bottom = turned.maxOf { it.second }
        val center = rotate((left + right) / 2f, (top + bottom) / 2f, degrees)
        return copy(centerX = center.first, centerY = center.second, width = (right - left).coerceAtLeast(1f),
            height = (bottom - top).coerceAtLeast(1f), angle = degrees.mod(360f), corners = if (mesh == null) picture else null)
    }

    /** How far the picture's quad was only moved from [original], or null when it changed in any other way. */
    private fun movedFrom(original: SelectionTransformPose): Pair<Float, Float>? {
        val from = original.sourceCorners(); val to = corners ?: return null
        val dx = to[0].first - from[0].first; val dy = to[0].second - from[0].second
        return (dx to dy).takeIf { to.indices.all { i -> abs(to[i].first - from[i].first - dx) < 1e-3f && abs(to[i].second - from[i].second - dy) < 1e-3f } }
    }

    fun affineFrom(original: SelectionTransformPose) = SelectionAffineTransform(
        original.centerX, original.centerY,
        width / original.width * if (flippedX) -1f else 1f,
        height / original.height * if (flippedY) -1f else 1f,
        angle, centerX - original.centerX, centerY - original.centerY,
    )

    fun sourceCorners(): List<Pair<Float, Float>> = corners ?: listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f).map { (x,y) ->
        point(if (flippedX) 1f-x else x, if (flippedY) 1f-y else y)
    }

    /** The same pose moved by ([dx], [dy]). */
    fun translated(dx: Float, dy: Float): SelectionTransformPose = copy(centerX = centerX + dx, centerY = centerY + dy,
        corners = corners?.map { (x, y) -> x + dx to y + dy }, mesh = mesh?.map { (x, y) -> x + dx to y + dy })

    fun rasterMappingFrom(original: SelectionTransformPose, overlap: SelectionOverlap = SelectionOverlap.COVER): SelectionRasterTransform =
        mesh?.let { SelectionMeshMapping(original.centerX-original.width/2, original.centerY-original.height/2, original.width, original.height, it, meshColumns, meshRows, meshSurface, overlap) } ?: movedFrom(original)?.let { (dx, dy) ->
            SelectionAffineTransform(original.centerX, original.centerY, 1f, 1f, 0f, dx, dy) } ?: corners?.let { SelectionProjectiveMapping(original.centerX-original.width/2, original.centerY-original.height/2,
            original.width, original.height, it) } ?: affineFrom(original)

    /** Affine controls after Distort operate on the retained original quad, never its raster preview. */
    fun withPose(next: SelectionTransformPose): SelectionTransformPose {
        val quad = mesh ?: corners ?: return next
        // A move alone keeps every pixel exactly as it was.
        if (next.width == width && next.height == height && next.angle == angle && next.flippedX == flippedX && next.flippedY == flippedY)
            return translated(next.centerX - centerX, next.centerY - centerY)
        val mappedPoints = quad.map { (x,y) ->
            val local = rotate(x-centerX, y-centerY, -angle)
            val mapped = rotate(local.first*next.width/width * if (next.flippedX != flippedX) -1f else 1f,
                local.second*next.height/height * if (next.flippedY != flippedY) -1f else 1f, next.angle)
            next.centerX+mapped.first to next.centerY+mapped.second
        }
        return if (mesh != null) next.copy(mesh = mappedPoints, corners = null) else next.copy(corners = mappedPoints)
    }

    fun lattice(): List<Pair<Float, Float>> = mesh ?: (0 until meshRows).flatMap { y -> (0 until meshColumns).map { x ->
        val q = sourceCorners(); val u=x/(meshColumns-1f); val v=y/(meshRows-1f)
        ((1-u)*(1-v)*q[0].first+u*(1-v)*q[1].first+u*v*q[2].first+(1-u)*v*q[3].first) to
            ((1-u)*(1-v)*q[0].second+u*(1-v)*q[1].second+u*v*q[2].second+(1-u)*v*q[3].second)
    } }

    /** Changes mesh density without baking the current deformation into pixels. */
    fun withMeshDensity(columns: Int, rows: Int): SelectionTransformPose {
        val nextColumns = columns.coerceIn(3, MAX_MESH_NODES)
        val nextRows = rows.coerceIn(3, MAX_MESH_NODES)
        if (nextColumns == meshColumns && nextRows == meshRows) return copy(mesh = lattice())
        // A net's points do not lie on the picture: it is measured as a mesh, then hung on the new net.
        if (mesh != null && meshSurface == SelectionMeshSurface.PULLED)
            return withMeshSurface(SelectionMeshSurface.THROUGH).withMeshDensity(nextColumns, nextRows).withMeshSurface(meshSurface)
        val old = mesh?.let {
            SelectionMeshMapping(
                0f,
                0f,
                1f,
                1f,
                it,
                meshColumns,
                meshRows,
                meshSurface,
            )
        }
        val q = sourceCorners()
        val sampled = (0 until nextRows).flatMap { y ->
            (0 until nextColumns).map { x ->
                val u = x / (nextColumns - 1f)
                val v = y / (nextRows - 1f)
                old?.forward(u, v)
                    ?: (((1-u)*(1-v)*q[0].first+u*(1-v)*q[1].first+u*v*q[2].first+(1-u)*v*q[3].first) to
                        ((1-u)*(1-v)*q[0].second+u*(1-v)*q[1].second+u*v*q[2].second+(1-u)*v*q[3].second))
            }
        }
        return copy(corners = null, mesh = sampled, meshColumns = nextColumns, meshRows = nextRows)
    }

    /** The same deformation held by points that shape it the other way ([surface]), as Mesh and Lattice trade places. */
    fun withMeshSurface(surface: SelectionMeshSurface): SelectionTransformPose {
        val nodes = mesh
        if (surface == meshSurface || nodes == null) return copy(meshSurface = surface)
        fun shown(points: List<Pair<Float, Float>>, by: SelectionMeshSurface) =
            SelectionMeshMapping.sampleNodes(points, meshColumns, meshRows, by)
        if (surface == SelectionMeshSurface.THROUGH) return copy(meshSurface = surface, mesh = shown(nodes, meshSurface))
        // The net's points are pushed out until the picture lies where each point of the mesh held it.
        var net: List<Pair<Float, Float>> = nodes
        repeat(NET_FIT_PASSES) {
            val at = shown(net, surface)
            net = net.mapIndexed { i, p -> p.first + nodes[i].first - at[i].first to p.second + nodes[i].second - at[i].second }
        }
        return copy(meshSurface = surface, mesh = net)
    }

    fun aligned(alignment: SelectionAlignment, referenceWidth: Float, referenceHeight: Float): SelectionTransformPose {
        val points = mesh ?: sourceCorners()
        val left = points.minOf { it.first }
        val right = points.maxOf { it.first }
        val top = points.minOf { it.second }
        val bottom = points.maxOf { it.second }
        val dx = when (alignment) {
            SelectionAlignment.LEFT -> -left
            SelectionAlignment.HORIZONTAL_CENTER -> referenceWidth / 2f - (left + right) / 2f
            SelectionAlignment.RIGHT -> referenceWidth - right
            else -> 0f
        }
        val dy = when (alignment) {
            SelectionAlignment.TOP -> -top
            SelectionAlignment.VERTICAL_CENTER -> referenceHeight / 2f - (top + bottom) / 2f
            SelectionAlignment.BOTTOM -> referenceHeight - bottom
            else -> 0f
        }
        return withPose(copy(centerX = centerX + dx, centerY = centerY + dy))
    }

    fun warp(index: Int, dx: Float, dy: Float): SelectionTransformPose {
        val points=lattice().mapIndexed { i,p -> if(i==index) p.first+dx to p.second+dy else p }
        val l=points.minOf { it.first }; val r=points.maxOf { it.first }; val t=points.minOf { it.second }; val b=points.maxOf { it.second }
        return copy(centerX=(l+r)/2,centerY=(t+b)/2,width=(r-l).coerceAtLeast(1f),height=(b-t).coerceAtLeast(1f),angle=0f,corners=null,mesh=points)
    }

    /** Moves a puppet pin with smooth radial falloff while other pins anchor their nodes. */
    fun puppetWarp(index: Int, dx: Float, dy: Float, anchored: Set<Int>): SelectionTransformPose {
        val source = lattice()
        val pivot = source.getOrNull(index) ?: return this
        val radius = max(width, height).coerceAtLeast(1f) * .42f
        val points = source.mapIndexed { node, point ->
            when {
                node in anchored -> point
                node == index -> point.first + dx to point.second + dy
                else -> {
                    val distance = hypot(point.first - pivot.first, point.second - pivot.second)
                    val normalized = (1f - distance / radius).coerceIn(0f, 1f)
                    val weight = normalized * normalized * (3f - 2f * normalized)
                    point.first + dx * weight to point.second + dy * weight
                }
            }
        }
        val left=points.minOf { it.first }; val right=points.maxOf { it.first }
        val top=points.minOf { it.second }; val bottom=points.maxOf { it.second }
        return copy(centerX=(left+right)/2, centerY=(top+bottom)/2, width=(right-left).coerceAtLeast(1f),
            height=(bottom-top).coerceAtLeast(1f), angle=0f, corners=null, mesh=points)
    }

    fun distort(node: SelectionTransformNode, dx: Float, dy: Float): SelectionTransformPose? {
        if (dx == 0f && dy == 0f) return this
        val indices = when (node) {
            SelectionTransformNode.TOP_LEFT -> setOf(0); SelectionTransformNode.TOP -> setOf(0,1)
            SelectionTransformNode.TOP_RIGHT -> setOf(1); SelectionTransformNode.RIGHT -> setOf(1,2)
            SelectionTransformNode.BOTTOM_RIGHT -> setOf(2); SelectionTransformNode.BOTTOM -> setOf(2,3)
            SelectionTransformNode.BOTTOM_LEFT -> setOf(3); SelectionTransformNode.LEFT -> setOf(3,0)
            else -> setOf(0,1,2,3)
        }
        val next = sourceCorners().mapIndexed { i,p -> if (i in indices) p.first+dx to p.second+dy else p }
        if (!SelectionProjectiveMapping.validCorners(next)) return null
        val left=next.minOf { it.first }; val right=next.maxOf { it.first }
        val top=next.minOf { it.second }; val bottom=next.maxOf { it.second }
        return SelectionTransformPose((left+right)/2, (top+bottom)/2, right-left, bottom-top, corners=next)
    }

    /**
     * Perspective: a corner's sideways move is mirrored by the corner beside it on the same top or
     * bottom edge, its up-down move by the corner on the same side, so that edge narrows or widens
     * about its middle. Edge handles move their edge as in Distort.
     */
    fun perspective(node: SelectionTransformNode, dx: Float, dy: Float): SelectionTransformPose? {
        val corner = when (node) {
            SelectionTransformNode.TOP_LEFT -> 0; SelectionTransformNode.TOP_RIGHT -> 1
            SelectionTransformNode.BOTTOM_RIGHT -> 2; SelectionTransformNode.BOTTOM_LEFT -> 3
            else -> return distort(node, dx, dy)
        }
        if (dx == 0f && dy == 0f) return this
        // Corners are 0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left.
        val acrossTop = when (corner) { 0 -> 1; 1 -> 0; 2 -> 3; else -> 2 }
        val acrossSide = when (corner) { 0 -> 3; 3 -> 0; 1 -> 2; else -> 1 }
        val next = sourceCorners().mapIndexed { index, (x, y) ->
            when (index) {
                corner -> x + dx to y + dy
                acrossTop -> x - dx to y
                acrossSide -> x to y - dy
                else -> x to y
            }
        }
        if (!SelectionProjectiveMapping.validCorners(next)) return null
        val left = next.minOf { it.first }; val right = next.maxOf { it.first }
        val top = next.minOf { it.second }; val bottom = next.maxOf { it.second }
        return SelectionTransformPose((left + right) / 2, (top + bottom) / 2, right - left, bottom - top, corners = next)
    }

    /**
     * Distort: a corner moves along whichever of its two edges the drag follows more, and a
     * side handle slides its edge along that edge's own direction.
     */
    fun edgeDistort(node: SelectionTransformNode, dx: Float, dy: Float): SelectionTransformPose? {
        if (dx == 0f && dy == 0f) return this
        val c = sourceCorners()
        fun unit(from: Int, to: Int): Pair<Float, Float> {
            val vx = c[to].first - c[from].first; val vy = c[to].second - c[from].second
            val length = kotlin.math.hypot(vx, vy)
            return if (length < 1e-3f) 0f to 0f else vx / length to vy / length
        }
        fun along(u: Pair<Float, Float>): Pair<Float, Float> = (dx * u.first + dy * u.second).let { u.first * it to u.second * it }
        val corner = when (node) {
            SelectionTransformNode.TOP_LEFT -> 0; SelectionTransformNode.TOP_RIGHT -> 1
            SelectionTransformNode.BOTTOM_RIGHT -> 2; SelectionTransformNode.BOTTOM_LEFT -> 3; else -> -1
        }
        // Corners are 0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left.
        val moves: Map<Int, Pair<Float, Float>> = if (corner >= 0) {
            val a = along(unit(corner, (corner + 1) % 4)); val b = along(unit(corner, (corner + 3) % 4))
            mapOf(corner to if (kotlin.math.hypot(a.first, a.second) >= kotlin.math.hypot(b.first, b.second)) a else b)
        } else {
            val (from, to) = when (node) {
                SelectionTransformNode.TOP -> 0 to 1; SelectionTransformNode.RIGHT -> 1 to 2
                SelectionTransformNode.BOTTOM -> 2 to 3; SelectionTransformNode.LEFT -> 3 to 0
                else -> return distort(node, dx, dy)
            }
            val move = along(unit(from, to))
            mapOf(from to move, to to move)
        }
        val next = c.mapIndexed { i, p -> moves[i]?.let { (mx, my) -> p.first + mx to p.second + my } ?: p }
        if (!SelectionProjectiveMapping.validCorners(next)) return null
        val left = next.minOf { it.first }; val right = next.maxOf { it.first }
        val top = next.minOf { it.second }; val bottom = next.maxOf { it.second }
        return SelectionTransformPose((left + right) / 2, (top + bottom) / 2, right - left, bottom - top, corners = next)
    }

    /** The scale of each axis against [original], in percent, as the Scale ratio fields show it. */
    fun scalePercent(original: SelectionTransformPose): Pair<Float, Float> =
        width / original.width * 100f to height / original.height * 100f

    /**
     * This pose at [nextWidth] by [nextHeight] and [nextAngle] degrees, with the point ([anchorX],
     * [anchorY]) (the reference point) left where it is, as typing a scale or an angle does.
     */
    fun scaledAbout(anchorX: Float, anchorY: Float, nextWidth: Float, nextHeight: Float, nextAngle: Float): SelectionTransformPose? {
        if (!listOf(anchorX, anchorY, nextWidth, nextHeight, nextAngle).all(Float::isFinite) || nextWidth < 1f || nextHeight < 1f) return null
        val local = rotate(centerX - anchorX, centerY - anchorY, -angle)
        val moved = rotate(local.first * nextWidth / width, local.second * nextHeight / height, nextAngle.mod(360f))
        return withPose(copy(centerX = anchorX + moved.first, centerY = anchorY + moved.second,
            width = nextWidth, height = nextHeight, angle = nextAngle.mod(360f)))
    }

    /**
     * A quarter turn about the box's centre, as Rotate 90° does. When an upright box's new left or
     * top would fall half a pixel off the grid, the box moves that half pixel back toward where the
     * edge was, so every pixel lands on a pixel and four turns end exactly where they began.
     */
    fun rotated90(clockwise: Boolean): SelectionTransformPose {
        val turned = withPose(copy(angle = (angle + if (clockwise) 90f else -90f).mod(360f)))
        if (mesh != null || corners != null || angle % 90f != 0f) return turned
        val sideways = angle == 90f || angle == 270f
        val oldWidth = if (sideways) height else width
        val oldHeight = if (sideways) width else height
        if (oldWidth % 1f != 0f || oldHeight % 1f != 0f) return turned
        // The upright extent swaps; the half-pixel part of the shift of each edge is dropped.
        val shiftX = (oldWidth - oldHeight) / 2f
        val shiftY = (oldHeight - oldWidth) / 2f
        return turned.copy(centerX = turned.centerX + truncate(shiftX) - shiftX, centerY = turned.centerY + truncate(shiftY) - shiftY)
    }

    /** A constrained parallelogram shear, separate from arbitrary four-corner distortion. */
    fun skew(node: SelectionTransformNode, dx: Float, dy: Float): SelectionTransformPose? {
        if (node == SelectionTransformNode.MOVE || node == SelectionTransformNode.ROTATE) return this
        val top = node in setOf(SelectionTransformNode.TOP_LEFT, SelectionTransformNode.TOP, SelectionTransformNode.TOP_RIGHT)
        val bottom = node in setOf(SelectionTransformNode.BOTTOM_LEFT, SelectionTransformNode.BOTTOM, SelectionTransformNode.BOTTOM_RIGHT)
        val left = node in setOf(SelectionTransformNode.TOP_LEFT, SelectionTransformNode.LEFT, SelectionTransformNode.BOTTOM_LEFT)
        val right = node in setOf(SelectionTransformNode.TOP_RIGHT, SelectionTransformNode.RIGHT, SelectionTransformNode.BOTTOM_RIGHT)
        val next = sourceCorners().mapIndexed { index, point ->
            (point.first + if ((top && index in 0..1) || (bottom && index in 2..3)) dx else 0f) to
                (point.second + if ((left && index in setOf(0, 3)) || (right && index in setOf(1, 2))) dy else 0f)
        }
        if (!SelectionProjectiveMapping.validCorners(next)) return null
        val l = next.minOf { it.first }; val r = next.maxOf { it.first }
        val t = next.minOf { it.second }; val b = next.maxOf { it.second }
        return copy(centerX = (l + r) / 2f, centerY = (t + b) / 2f,
            width = (r - l).coerceAtLeast(1f), height = (b - t).coerceAtLeast(1f),
            angle = 0f, corners = next, mesh = null)
    }

    fun drag(node: SelectionTransformNode, startX: Float, startY: Float, x: Float, y: Float,
             mode: SelectionTransformMode): SelectionTransformPose {
        if (mode == SelectionTransformMode.DISTORT) return distort(node, x-startX, y-startY) ?: this
        if (mode == SelectionTransformMode.EDGE_DISTORT) return edgeDistort(node, x-startX, y-startY) ?: this
        if (mode == SelectionTransformMode.SCALE && node == SelectionTransformNode.ROTATE) return this
        if (mode == SelectionTransformMode.PERSPECTIVE) return perspective(node, x-startX, y-startY) ?: this
        if (mode == SelectionTransformMode.SKEW && node != SelectionTransformNode.MOVE) return skew(node, x-startX, y-startY) ?: this
        if (node == SelectionTransformNode.MOVE) return withPose(copy(centerX = centerX + x - startX, centerY = centerY + y - startY))
        if (node == SelectionTransformNode.ROTATE || mode == SelectionTransformMode.ROTATE) {
            val delta = atan2(y - centerY, x - centerX) - atan2(startY - centerY, startX - centerX)
            return withPose(copy(angle = (angle + Math.toDegrees(delta.toDouble()).toFloat()).mod(360f)))
        }
        val delta = rotate(x - startX, y - startY, -angle)
        val sx = (node.x - .5f) * 2f
        val sy = (node.y - .5f) * 2f
        var nextWidth = if (sx == 0f) width else (width + delta.first * sx).coerceAtLeast(1f)
        var nextHeight = if (sy == 0f) height else (height + delta.second * sy).coerceAtLeast(1f)
        if (mode == SelectionTransformMode.UNIFORM) {
            val scale = when {
                sx == 0f -> nextHeight / height
                sy == 0f -> nextWidth / width
                else -> 1f + (delta.first * sx * width + delta.second * sy * height) / (width * width + height * height)
            }.coerceAtLeast(max(1f / width, 1f / height))
            nextWidth = width * scale; nextHeight = height * scale
        }
        val anchor = point(1f - node.x, 1f - node.y)
        val offset = rotate((.5f - node.x) * nextWidth, (.5f - node.y) * nextHeight, angle)
        return withPose(copy(centerX = anchor.first - offset.first, centerY = anchor.second - offset.second,
            width = nextWidth, height = nextHeight))
    }

    companion object {
        private const val NET_FIT_PASSES = 40

        fun rotate(x: Float, y: Float, angle: Float): Pair<Float, Float> {
            val rad = Math.toRadians(angle.toDouble())
            return (x * cos(rad) - y * sin(rad)).toFloat() to (x * sin(rad) + y * cos(rad)).toFloat()
        }
    }
}
