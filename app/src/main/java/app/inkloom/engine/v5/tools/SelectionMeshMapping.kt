package app.inkloom.engine.v5.tools

import kotlin.math.*

/**
 * How a transform's points shape the picture between them. [THROUGH] passes through every point (mesh
 * transformation); [PULLED] only leans toward the inner ones, as a sheet hung on a control net (lattice).
 */
enum class SelectionMeshSurface { THROUGH, PULLED }

/** Where a deformed picture folds over itself: [COVER] shows only the folded-over part, [BLEND] both, one over the other. */
enum class SelectionOverlap { COVER, BLEND }

/** The most points a mesh has along a side. */
const val MAX_MESH_NODES = 11

/** Interpolating mesh or control lattice, tessellated once per draft. Inverse bins bound per-pixel work. */
class SelectionMeshMapping(val left: Float, val top: Float, val width: Float, val height: Float,
    val nodes: List<Pair<Float, Float>>, val columns: Int = 4, val rows: Int = 4,
    val surface: SelectionMeshSurface = SelectionMeshSurface.THROUGH,
    val overlap: SelectionOverlap = SelectionOverlap.COVER) : SelectionRasterTransform {
    init {
        require(columns in 3..MAX_MESH_NODES && rows in 3..MAX_MESH_NODES)
        require(nodes.size == columns * rows && nodes.all { it.first.isFinite() && it.second.isFinite() })
    }
    override val isIdentity = nodes.indices.all { i ->
        abs(nodes[i].first-(left+width*(i%columns)/(columns-1f))) < .0001f &&
            abs(nodes[i].second-(top+height*(i/columns)/(rows-1f))) < .0001f
    }
    private fun sample(u: Float,v: Float) = sample(nodes,columns,rows,surface,u,v)
    override fun forward(x: Float,y: Float) = sample((x-left)/width,(y-top)/height)
    override fun inverseCoefficients(): FloatArray = error("Mesh uses a spatial inverse, not a homography")
    private val steps=steps()
    val vertices = sheet(steps)
    private fun sheet(steps: Int) = (0..steps).flatMap { y -> (0..steps).map { x -> sample(x.toFloat()/steps,y.toFloat()/steps) } }
    /** So many pieces to a side that a curve strays from its straight pieces by no more than [FLAT] of a pixel. */
    private fun steps(): Int {
        val few=max(24,max(columns-1,rows-1)*8)
        val coarse=sheet(few)
        fun bend(at: Int,step: Int): Float {
            val a=coarse[at-step]; val b=coarse[at]; val c=coarse[at+step]
            return hypot(a.first-2*b.first+c.first,a.second-2*b.second+c.second)/8
        }
        var most=0f
        for(y in 0..few) for(x in 0..few) {
            val at=y*(few+1)+x
            if(x in 1 until few) most=max(most,bend(at,1))
            if(y in 1 until few) most=max(most,bend(at,few+1))
        }
        // Twice as many pieces stray a quarter as far.
        return ceil(few*sqrt(most/FLAT)).toInt().coerceIn(few,max(few,MOST_STEPS))
    }
    val minX=vertices.minOf { it.first }; val maxX=vertices.maxOf { it.first }
    val minY=vertices.minOf { it.second }; val maxY=vertices.maxOf { it.second }
    private data class Triangle(val a:Int,val b:Int,val c:Int)
    private val triangles = (0 until steps).flatMap { y -> (0 until steps).flatMap { x ->
        val a=y*(steps+1)+x; listOf(Triangle(a,a+1,a+steps+2),Triangle(a,a+steps+2,a+steps+1))
    } }
    private class InverseTriangle(val triangle: Triangle, nodes: List<Pair<Float,Float>>, steps: Int,
        left: Float, top: Float, width: Float, height: Float) {
        private val a=nodes[triangle.a]; private val b=nodes[triangle.b]; private val c=nodes[triangle.c]
        private val determinant=(b.second-c.second).toDouble()*(a.first-c.first)+(c.first-b.first).toDouble()*(a.second-c.second)
        val valid=abs(determinant)>=1e-8f
        /** Which way round the piece lies; one unlike the sheet as a whole is folded over. */
        val turned=determinant<0
        val ax=(b.second-c.second)/determinant; val ay=(c.first-b.first)/determinant
        val ac=-(ax*c.first+ay*c.second)
        val bx=(c.second-a.second)/determinant; val by=(a.first-c.first)/determinant
        val bc=-(bx*c.first+by*c.second)
        private val cx=(triangle.c%(steps+1)).toFloat(); private val cy=(triangle.c/(steps+1)).toFloat()
        private val ux=triangle.a%(steps+1)-cx; private val vx=triangle.b%(steps+1)-cx
        private val uy=triangle.a/(steps+1)-cy; private val vy=triangle.b/(steps+1)-cy
        val sx=width/steps*(ax*ux+bx*vx); val sy=width/steps*(ay*ux+by*vx)
        val sc=left+width/steps*(ac*ux+bc*vx+cx)
        val tx=height/steps*(ax*uy+bx*vy); val ty=height/steps*(ay*uy+by*vy)
        val tc=top+height/steps*(ac*uy+bc*vy+cy)
    }
    private val cells=(steps/2).coerceIn(32,64)
    private val bins=Array(cells*cells) { mutableListOf<InverseTriangle>() }
    private fun bx(x: Float)=floor((x-minX)/max(1f,maxX-minX)*cells).toInt().coerceIn(0,cells-1)
    private fun by(y: Float)=floor((y-minY)/max(1f,maxY-minY)*cells).toInt().coerceIn(0,cells-1)
    init {
        val pieces=triangles.map { it to InverseTriangle(it,vertices,steps,left,top,width,height) }.filter { it.second.valid }
        // The sheet's own way round is its outline's: a picture flipped as a whole is not folded.
        val outline=(0..steps).map { it }+(1..steps).map { it*(steps+1)+steps }+
            (steps-1 downTo 0).map { steps*(steps+1)+it }+(steps-1 downTo 1).map { it*(steps+1) }
        val area=outline.indices.sumOf { i ->
            val p=vertices[outline[i]]; val q=vertices[outline[(i+1)%outline.size]]
            p.first.toDouble()*q.second-q.first.toDouble()*p.second
        }
        // Later pieces lie on top, so what is folded over goes in last.
        pieces.sortedBy { it.second.turned!=(area<0) }.forEach { (t,inverse) ->
            val p=listOf(vertices[t.a],vertices[t.b],vertices[t.c])
            for(y in by(p.minOf { it.second })..by(p.maxOf { it.second }))
                for(x in bx(p.minOf { it.first })..bx(p.maxOf { it.first })) bins[y*cells+x].add(inverse)
        }
    }
    /** Fixed source order gives deterministic frontmost triangles when the lattice folds; the folded-over part is in front. */
    fun inverse(x: Float,y: Float): Pair<Float,Float> {
        if(x<minX || x>maxX || y<minY || y>maxY) return -1e10f to -1e10f
        val candidates=bins[by(y)*cells+bx(x)]
        for(i in candidates.indices.reversed()) {
            val t=candidates[i]
            val wa=t.ax*x+t.ay*y+t.ac
            val wb=t.bx*x+t.by*y+t.bc
            if(wa >= -1e-5f && wb >= -1e-5f && wa+wb <= 1.00001f) {
                return (t.sx*x+t.sy*y+t.sc).toFloat() to (t.tx*x+t.ty*y+t.tc).toFloat()
            }
        }
        return -1e10f to -1e10f
    }

    /** Every part of the source that lies at ([x], [y]), the lowest first. */
    fun inverseAll(x: Float,y: Float): List<Pair<Float,Float>> {
        if(x<minX || x>maxX || y<minY || y>maxY) return emptyList()
        val found=ArrayList<Pair<Float,Float>>(2)
        for(t in bins[by(y)*cells+bx(x)]) {
            val wa=t.ax*x+t.ay*y+t.ac
            val wb=t.bx*x+t.by*y+t.bc
            if(wa < -1e-5f || wb < -1e-5f || wa+wb > 1.00001f) continue
            val sx=(t.sx*x+t.sy*y+t.sc).toFloat(); val sy=(t.tx*x+t.ty*y+t.tc).toFloat()
            // Two pieces share an edge: that is one place of the source, not two sheets.
            if(found.none { abs(it.first-sx)<.01f && abs(it.second-sy)<.01f }) found.add(sx to sy)
        }
        return found
    }

    companion object {
        private const val FLAT = .3f
        private const val MOST_STEPS = 128

        /** Where the picture lies at each of [points]' own places, without building the whole sheet. */
        fun sampleNodes(points: List<Pair<Float,Float>>,columns: Int,rows: Int,surface: SelectionMeshSurface) =
            points.indices.map { sample(points,columns,rows,surface,(it%columns)/(columns-1f),(it/columns)/(rows-1f)) }

        private fun cubic(a: Float,b: Float,c: Float,d: Float,t: Float) =
            b + .5f*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)))
        private class Span(val first: Int, val a: Float, val b: Float, val c: Float)
        /**
         * The three points of a side of [count] that pull at [x] (0..count-1), and how hard: a quadratic
         * B-spline held at both ends, run so that evenly placed points leave the picture as it is.
         */
        private fun span(count: Int, x: Float): Span {
            val spans=count-2; val end=count-1f
            val t=when {
                spans==1 -> x/2
                x<1.5f -> 2-sqrt(max(0f,4-2*x))
                x>end-1.5f -> spans-(2-sqrt(max(0f,4-2*(end-x))))
                else -> x-.5f
            }
            val k=t.toInt().coerceIn(0,spans-1)
            val before=max(k-1,0); val after=min(k+2,spans)
            val a=(k+1-t)*(k+1-t)/(k+1-before); val c=(t-k)*(t-k)/(after-k)
            return Span(k,a,1-a-c,c)
        }
        private fun pulled(nodes: List<Pair<Float,Float>>,columns: Int,rows: Int,u: Float,v: Float): Pair<Float,Float> {
            val h=span(columns,u.coerceIn(0f,1f)*(columns-1)); val s=span(rows,v.coerceIn(0f,1f)*(rows-1))
            var x=0f; var y=0f
            for(j in 0..2) for(i in 0..2) {
                val weight=(if(i==0) h.a else if(i==1) h.b else h.c)*(if(j==0) s.a else if(j==1) s.b else s.c)
                val p=nodes[(s.first+j)*columns+h.first+i]
                x+=p.first*weight; y+=p.second*weight
            }
            return x to y
        }
        private fun sample(nodes: List<Pair<Float,Float>>,columns: Int,rows: Int,surface: SelectionMeshSurface,u: Float,v: Float): Pair<Float,Float> {
            if(surface==SelectionMeshSurface.PULLED) return pulled(nodes,columns,rows,u,v)
            val gx=u.coerceIn(0f,1f)*(columns-1); val gy=v.coerceIn(0f,1f)*(rows-1)
            val ix=min(columns-2,gx.toInt()); val iy=min(rows-2,gy.toInt())
            fun component(horizontal: Boolean): Float {
                fun at(x: Int,y: Int): Float {
                    // Linear extrapolation at the boundary keeps an undeformed lattice exactly affine.
                    fun row(yy: Int): Float {
                        fun p(xx: Int) = nodes[yy*columns+xx].let { if(horizontal) it.first else it.second }
                        return when { x<0 -> 2*p(0)-p(1); x>=columns -> 2*p(columns-1)-p(columns-2); else -> p(x) }
                    }
                    return when { y<0 -> 2*row(0)-row(1); y>=rows -> 2*row(rows-1)-row(rows-2); else -> row(y) }
                }
                val r=FloatArray(4) { j -> cubic(at(ix-1,iy+j-1),at(ix,iy+j-1),at(ix+1,iy+j-1),at(ix+2,iy+j-1),gx-ix) }
                return cubic(r[0],r[1],r[2],r[3],gy-iy)
            }
            return component(true) to component(false)
        }
    }
}
