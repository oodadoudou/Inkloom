package app.inkloom.engine.v5.surface
import app.inkloom.engine.v5.tools.*
import org.junit.Assert.*
import org.junit.Test

class SelectionMeshMappingTest {
    @Test fun identityAndInternalControlPointRoundTrip() {
        val original=SelectionTransformPose(150f,150f,240f,240f)
        val identity=SelectionMeshMapping(30f,30f,240f,240f,original.lattice())
        assertTrue(identity.isIdentity)
        for(y in 31..269 step 17) for(x in 31..269 step 17) {
            val p=identity.inverse(x.toFloat(),y.toFloat()); assertEquals(x.toFloat(),p.first,.001f); assertEquals(y.toFloat(),p.second,.001f)
        }
        val warped=original.warp(5,20f,10f)
        val map=warped.rasterMappingFrom(original) as SelectionMeshMapping
        val point=map.forward(110f,110f)
        assertEquals(130f,point.first,.001f); assertEquals(120f,point.second,.001f)
        val inverse=map.inverse(point.first,point.second)
        assertEquals(110f,inverse.first,.001f); assertEquals(110f,inverse.second,.001f)
        assertEquals(-1e10f,map.inverse(-500f,-500f).first,0f)
    }
    @Test fun affineAfterWarpKeepsEveryControlPointAndCancelSourceImmutable() {
        val original=SelectionTransformPose(150f,150f,240f,240f)
        val warp=original.warp(5,20f,10f)
        val moved=warp.withPose(warp.copy(centerX=warp.centerX+15,centerY=warp.centerY-20))
        warp.mesh!!.zip(moved.mesh!!).forEach { (a,b) -> assertEquals(a.first+15,b.first,.001f); assertEquals(a.second-20,b.second,.001f) }
        assertNull(original.mesh)
    }
    @Test fun foldedMeshInverseIsDeterministicAndFinite() {
        val original=SelectionTransformPose(150f,150f,240f,240f)
        val map=original.warp(0,210f,210f).rasterMappingFrom(original) as SelectionMeshMapping
        for(y in 30..270 step 7) for(x in 30..270 step 7) {
            val a=map.inverse(x.toFloat(),y.toFloat()); assertEquals(a,map.inverse(x.toFloat(),y.toFloat())); assertTrue(a.first.isFinite() && a.second.isFinite())
        }
    }

    @Test fun adjustableMeshDensityKeepsIdentityAndResamplesDeformation() {
        val original=SelectionTransformPose(150f,150f,240f,240f)
        for(divisions in 2..8) {
            val density=original.withMeshDensity(divisions+1,divisions+1)
            assertEquals((divisions+1)*(divisions+1),density.mesh!!.size)
            assertTrue(density.rasterMappingFrom(original).isIdentity)
        }
        val warped=original.warp(5,20f,10f).withMeshDensity(7,5)
        assertEquals(35,warped.mesh!!.size)
        val map=warped.rasterMappingFrom(original) as SelectionMeshMapping
        assertEquals(7,map.columns)
        assertEquals(5,map.rows)
        val moved=map.forward(110f,110f)
        assertTrue(moved.first > 110f)
        assertTrue(moved.second > 110f)
    }

    @Test fun alignmentUsesVisibleBoundsWithoutFlatteningMesh() {
        val original=SelectionTransformPose(150f,150f,100f,80f).withMeshDensity(5,5).warp(12,20f,10f)
        val left=original.aligned(SelectionAlignment.LEFT,400f,300f)
        assertEquals(0f,left.mesh!!.minOf { it.first },.001f)
        assertEquals(original.mesh!!.size,left.mesh!!.size)
        val bottom=left.aligned(SelectionAlignment.BOTTOM,400f,300f)
        assertEquals(300f,bottom.mesh!!.maxOf { it.second },.001f)
    }

    @Test fun puppetWarpUsesSmoothFalloffAndHonorsAnchorPins() {
        val original=SelectionTransformPose(150f,150f,240f,240f).withMeshDensity(7,7)
        val moving=24
        val anchor=0
        val deformed=original.puppetWarp(moving,36f,-18f,setOf(anchor))
        assertEquals(original.mesh!![anchor],deformed.mesh!![anchor])
        assertEquals(original.mesh!![moving].first+36f,deformed.mesh!![moving].first,.001f)
        assertEquals(original.mesh!![moving].second-18f,deformed.mesh!![moving].second,.001f)
        val neighbor=moving+1
        assertTrue(deformed.mesh!![neighbor].first > original.mesh!![neighbor].first)
        assertTrue(deformed.mesh!![neighbor].first < original.mesh!![neighbor].first+36f)
        assertFalse(deformed.rasterMappingFrom(original).isIdentity)
    }

    @Test fun evenlyPlacedLatticeLeavesThePictureAsItIs() {
        val original=SelectionTransformPose(150f,150f,240f,240f,meshSurface=SelectionMeshSurface.PULLED)
        for(divisions in 2..10) {
            val map=original.withMeshDensity(divisions+1,divisions+1).rasterMappingFrom(original)
            for(at in 30..270 step 16) {
                val p=map.forward(at.toFloat(),300f-at)
                assertEquals("$divisions divisions",at.toFloat(),p.first,.01f); assertEquals(300f-at,p.second,.01f)
            }
        }
    }

    @Test fun aLatticePointOnlyPullsThePicture() {
        val original=SelectionTransformPose(150f,150f,240f,240f,meshSurface=SelectionMeshSurface.PULLED)
        fun middle(divisions: Int): Float {
            val net=original.withMeshDensity(divisions+1,divisions+1)
            return net.warp((divisions+1)*(divisions+1)/2,100f,0f).rasterMappingFrom(original).forward(150f,150f).first-150f
        }
        assertEquals("a quarter of the way with one point inside",25f,middle(2),.01f)
        assertEquals("nine sixteenths among more points",56.25f,middle(4),.01f)
        // A corner is held, not pulled.
        assertEquals(50f,original.withMeshDensity(5,5).warp(0,20f,0f).rasterMappingFrom(original).forward(30f,30f).first,.01f)
    }

    @Test fun meshAndLatticeTradePlacesWithoutMovingThePicture() {
        val original=SelectionTransformPose(150f,150f,240f,240f)
        val mesh=original.withMeshDensity(5,5).warp(12,30f,-20f).warp(6,-12f,8f)
        val lattice=mesh.withMeshSurface(SelectionMeshSurface.PULLED)
        val shown=lattice.rasterMappingFrom(original)
        for(row in 0..4) for(column in 0..4) {
            val p=shown.forward(30f+60*column,30f+60*row); val held=mesh.mesh!![row*5+column]
            assertEquals(held.first,p.first,.05f); assertEquals(held.second,p.second,.05f)
        }
        lattice.withMeshSurface(SelectionMeshSurface.THROUGH).mesh!!.zip(mesh.mesh!!).forEach { (a,b) -> assertEquals(a.first,b.first,.05f) }
    }

    @Test fun whatIsFoldedOverLiesOnTopFromEitherSide() {
        val original=SelectionTransformPose(150f,150f,240f,240f)
        for((column,to) in listOf(0 to 240f,2 to 60f)) {
            // One whole side carried past the middle.
            val folded=(0..2).fold(original.withMeshDensity(3,3)) { pose,row -> pose.warp(row*3+column,to-(30f+120*column),0f) }
            val map=folded.rasterMappingFrom(original,SelectionOverlap.BLEND) as SelectionMeshMapping
            val x=if(column==0) 200f else 100f
            val sheets=map.inverseAll(x,150f)
            assertEquals("two parts lie here",2,sheets.size)
            val turned=sheets.single { if(column==0) it.first<150f else it.first>150f }
            assertEquals("the side brought over is the last, the top one",turned,sheets.last())
            assertEquals(turned.first,map.inverse(x,150f).first,.5f)
        }
        assertEquals(1,(original.lattice().let { original.copy(mesh=it) }.rasterMappingFrom(original,SelectionOverlap.BLEND) as SelectionMeshMapping).inverseAll(110f,110f).size)
    }
}
