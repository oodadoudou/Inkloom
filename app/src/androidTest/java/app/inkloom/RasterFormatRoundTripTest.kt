package app.inkloom

import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.*
import app.inkloom.engine.v5.surface.*
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class RasterFormatRoundTripTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun layeredFormatsRetainGroupsPixelsOpacityAndVisibility() {
        val assets=DocumentAssetService(context); val pixels=PixelTileSurface(64,64)
        pixels.beginWrite("fixture").use { write -> for(y in 10 until 30) for(x in 10 until 30) write.setPixel(x,y,Color.RED); write.commit().close() }
        val ref=assets.saveRasterTileSurface(pixels)
        val group=InkLayer(name="漫画組",role=LayerRole.FOLDER,opacity=.6f)
        val layer=InkLayer(name="线稿",parentId=group.id,rasterTileSurface=ref,blendMode=LayerBlendMode.MULTIPLY,visible=true)
        val page=InkPage(width=64f,height=64f,layers=listOf(layer,group),dpi=144f)
        try { for(format in listOf(RasterFileFormat.OPEN_RASTER,RasterFileFormat.PSD,RasterFileFormat.LAYERED_PNG)) {
            val file=File(context.cacheDir,"stack-roundtrip.${format.extension}")
            try {
                assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,format))
                val imported=assets.importArtwork(Uri.fromFile(file),file.name).pages.single()
                val folder=imported.layers.single { it.role==LayerRole.FOLDER }; val child=imported.layers.single { it.role!=LayerRole.FOLDER }
                assertEquals(group.name,folder.name); assertEquals(group.opacity,folder.opacity,.005f)
                assertEquals(folder.id,child.parentId); assertEquals(layer.name,child.name); assertEquals(layer.blendMode,child.blendMode)
                assertEquals(Color.RED,assets.loadRasterTileSurface(requireNotNull(child.rasterTileSurface)).pixelAt(20,20))
                assertEquals(assets.renderPageCompositeSurface(page,64,64).pixelAt(20,20),assets.renderPageCompositeSurface(imported,64,64).pixelAt(20,20))
            } finally { file.delete() }
        } } finally { assets.releaseRasterTileReservation(ref) }
    }
    @Test fun tiffAndJpegUseRealEncodingAndAlphaContract() {
        val assets=DocumentAssetService(context); val shape=PageElement.Shape(x=0f,y=0f,width=64f,height=64f,layerId="ink",kind=ShapeKind.RECTANGLE,fillArgb=0xff336699,strokeWidth=0f)
        val page=InkPage(width=64f,height=64f,layers=listOf(InkLayer(id="ink",name="Ink")),elements=listOf(shape))
        for(format in listOf(RasterFileFormat.TIFF,RasterFileFormat.JPEG)) {
            val file=File(context.cacheDir,"flat-test.${format.extension}")
            try {
                assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,format))
                if(format==RasterFileFormat.TIFF) assertEquals(0xff336699.toInt(),TiffRasterCodec.read(file).single().pixels[32*64+32])
                else { val image=android.graphics.BitmapFactory.decodeFile(file.path); try { assertEquals(255,image.getPixel(32,32) ushr 24) } finally { image.recycle() } }
            } finally { file.delete() }
        }
    }
    @Test fun groupMaskAndClippedPixelsRoundTripInPsdAndLayeredPng() {
        val assets=DocumentAssetService(context); val pixels=PixelTileSurface(64,64)
        pixels.beginWrite("fixture").use { write -> for(y in 10 until 30) for(x in 10 until 30) write.setPixel(x,y,Color.RED); write.commit().close() }
        val ref=assets.saveRasterTileSurface(pixels); val mask=MaskTileSurface(64,64,initialDefaultAlpha=255)
        mask.beginWrite("hole").use { it.setAlpha(20,20,0); it.commit().close() }; val maskRef=assets.saveMaskTileSurface(mask.snapshot())
        val group=InkLayer(name="Group",role=LayerRole.FOLDER,mask=LayerMask(surface=maskRef))
        val layer=InkLayer(name="Ink",rasterTileSurface=ref,parentId=group.id)
        val page=InkPage(width=64f,height=64f,layers=listOf(layer,group))
        try { for(format in listOf(RasterFileFormat.PSD,RasterFileFormat.LAYERED_PNG)) {
            val file=File(context.cacheDir,"mask-roundtrip.${format.extension}")
            try { assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,format))
                val restored=assets.importArtwork(Uri.fromFile(file),file.name).pages.single()
                assertEquals(0,assets.renderPageCompositeSurface(restored,64,64).pixelAt(20,20))
                assertEquals(Color.RED,assets.renderPageCompositeSurface(restored,64,64).pixelAt(15,15))
                assertNotNull(restored.layers.first { it.role==LayerRole.FOLDER }.mask)
            } finally { file.delete() }
        } } finally { assets.releaseRasterTileReservation(ref); assets.releaseAssetReservation(maskRef.assetPath) }
    }

    @Test fun draftLayersAreLeftOutOfInterchangeByDefaultIncludedOnRequestAndKeptAsDraftsInLayeredPng() {
        val assets=DocumentAssetService(context)
        fun solid(color:Int,left:Int)=PixelTileSurface(64,64).also { surface ->
            surface.beginWrite("fixture").use { write -> for(y in 10 until 30) for(x in left until left+20) write.setPixel(x,y,color); write.commit().close() }
        }
        val draftRef=assets.saveRasterTileSurface(solid(Color.BLUE,5)); val finalRef=assets.saveRasterTileSurface(solid(Color.RED,35))
        val sketch=InkLayer(name="Sketch",rasterTileSurface=draftRef,draft=true,reference=true)
        val final=InkLayer(name="Final",rasterTileSurface=finalRef)
        val page=InkPage(width=64f,height=64f,layers=listOf(sketch,final))
        fun roundTrip(format:RasterFileFormat,include:Boolean):InkPage {
            val file=File(context.cacheDir,"draft-roundtrip.${format.extension}")
            try {
                assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,format,includeDraftLayers=include))
                return assets.importArtwork(Uri.fromFile(file),file.name).pages.single()
            } finally { file.delete() }
        }
        try {
            for(format in listOf(RasterFileFormat.PSD,RasterFileFormat.OPEN_RASTER)) {
                val excluded=roundTrip(format,false)
                assertEquals("$format leaves drafts out by default",listOf("Final"),excluded.layers.map { it.name })
                assertEquals(0,assets.renderPageCompositeSurface(excluded,64,64).pixelAt(10,20))
                val included=roundTrip(format,true).layers.single { it.name=="Sketch" }
                assertEquals("$format writes included drafts with their pixels, not blank",
                    Color.BLUE,assets.loadRasterTileSurface(requireNotNull(included.rasterTileSurface)).pixelAt(10,20))
                assertFalse(included.draft)
            }
            val layered=roundTrip(RasterFileFormat.LAYERED_PNG,false)
            val restored=layered.layers.single { it.name=="Sketch" }
            assertTrue("the Inkloom layered package keeps the draft flag",restored.draft); assertTrue(restored.reference)
            assertEquals(Color.BLUE,assets.loadRasterTileSurface(requireNotNull(restored.rasterTileSurface)).pixelAt(10,20))
            assertEquals("restored drafts stay out of page output",0,assets.renderPageCompositeSurface(layered,64,64).pixelAt(10,20))
            val file=File(context.cacheDir,"draft-stack.zip")
            try {
                assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,RasterFileFormat.LAYERED_PNG))
                val xml=java.util.zip.ZipFile(file).use { zip -> zip.getInputStream(zip.getEntry("stack.xml")).bufferedReader().readText() }
                assertTrue("third-party ORA readers see the draft hidden",Regex("name=\"Sketch\"[^>]*visibility=\"hidden\"").containsMatchIn(xml))
            } finally { file.delete() }
        } finally { assets.releaseRasterTileReservation(draftRef); assets.releaseRasterTileReservation(finalRef) }
    }

    @Test fun layeredPngKeepsDraftFlagsAndPixelsWhetherOrNotDraftsAreIncluded() {
        val assets=DocumentAssetService(context)
        fun solid(color:Int,left:Int)=PixelTileSurface(64,64).also { surface ->
            surface.beginWrite("fixture").use { write -> for(y in 10 until 30) for(x in left until left+20) write.setPixel(x,y,color); write.commit().close() }
        }
        val draftRef=assets.saveRasterTileSurface(solid(Color.BLUE,5)); val nestedRef=assets.saveRasterTileSurface(solid(Color.GREEN,35))
        val sketch=InkLayer(id="sketch",name="Sketch",rasterTileSurface=draftRef,draft=true)
        val folder=InkLayer(id="folder",name="Roughs",role=LayerRole.FOLDER,draft=true)
        val nested=InkLayer(id="nested",name="Nested",parentId=folder.id,rasterTileSurface=nestedRef)
        val page=InkPage(width=64f,height=64f,layers=listOf(sketch,folder,nested))
        try { for(include in listOf(false,true)) {
            val file=File(context.cacheDir,"layered-draft-$include.zip")
            try {
                assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,RasterFileFormat.LAYERED_PNG,includeDraftLayers=include))
                val restored=assets.importArtwork(Uri.fromFile(file),file.name).pages.single()
                fun layer(name:String)=restored.layers.single { it.name==name }
                assertTrue("include=$include keeps the layer draft flag",layer("Sketch").draft)
                assertTrue("include=$include keeps the folder draft flag",layer("Roughs").draft)
                assertFalse(layer("Nested").draft)
                assertTrue("nested layers still inherit the folder draft",LayerHierarchy.effectiveDraft(restored.layers,layer("Nested")))
                assertEquals(Color.BLUE,assets.loadRasterTileSurface(requireNotNull(layer("Sketch").rasterTileSurface)).pixelAt(10,20))
                assertEquals(Color.GREEN,assets.loadRasterTileSurface(requireNotNull(layer("Nested").rasterTileSurface)).pixelAt(40,20))
            } finally { file.delete() }
        } } finally { assets.releaseRasterTileReservation(draftRef); assets.releaseRasterTileReservation(nestedRef) }
    }

    @Test fun anOmittedClippedFolderWithAnAdjustmentDoesNotBlockInterchangeExport() {
        val assets=DocumentAssetService(context)
        val ref=assets.saveRasterTileSurface(PixelTileSurface(64,64).also { s ->
            s.beginWrite("kept").use { w -> w.setPixel(20,20,Color.RED); w.commit().close() } })
        val page=InkPage(width=64f,height=64f,layers=listOf(
            InkLayer(id="base",name="Draft",draft=true),
            InkLayer(id="group",name="Clipped",role=LayerRole.FOLDER,clippedToBelow=true),
            InkLayer(id="adjust",name="Adjustment",parentId="group",role=LayerRole.ADJUSTMENT,adjustment=LayerAdjustment()),
            InkLayer(id="kept",name="Kept",rasterTileSurface=ref)))
        try { for(format in listOf(RasterFileFormat.PSD,RasterFileFormat.OPEN_RASTER)) {
            val file=File(context.cacheDir,"omitted-group.${format.extension}")
            try {
                assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,format))
                val restored=assets.importArtwork(Uri.fromFile(file),file.name).pages.single()
                assertEquals("$format exports only the unrelated layer",listOf("Kept"),restored.layers.map { it.name })
                assertEquals(Color.RED,assets.loadRasterTileSurface(requireNotNull(restored.layers.single().rasterTileSurface)).pixelAt(20,20))
            } finally { file.delete() }
        } } finally { assets.releaseRasterTileReservation(ref) }
    }

    @Test fun psdKeepsCurvesAndLevelsAdjustmentLayersAndRefusesOtherKinds() {
        val assets=DocumentAssetService(context)
        val ref=assets.saveRasterTileSurface(PixelTileSurface(64,64).also { s ->
            s.beginWrite("base").use { w -> for(y in 0 until 64) for(x in 0 until 64) w.setPixel(x,y,Color.rgb(x*4,y*4,128)); w.commit().close() } })
        val mask=MaskTileSurface(64,64,initialDefaultAlpha=255)
        mask.beginWrite("top hidden").use { w -> for(y in 0 until 32) for(x in 0 until 64) w.setAlpha(x,y,0); w.commit().close() }
        val maskRef=assets.saveMaskTileSurface(mask.snapshot())
        val curves=LayerAdjustment(kind=LayerAdjustmentKind.CURVES,curveSmooth=true,redCurveSmooth=true,greenCurveSmooth=true,blueCurveSmooth=true,
            curve=listOf(AdjustmentCurvePoint(0f,0f),AdjustmentCurvePoint(128/255f,179/255f),AdjustmentCurvePoint(1f,1f)))
        val levels=LayerAdjustment(kind=LayerAdjustmentKind.LEVELS,inputBlack=26/255f,inputGamma=1.5f,outputWhite=230/255f)
        val page=InkPage(width=64f,height=64f,layers=listOf(InkLayer(id="base",name="Base",rasterTileSurface=ref),
            InkLayer(id="curves",name="色調曲線 1",role=LayerRole.ADJUSTMENT,adjustment=curves,clippedToBelow=true),
            InkLayer(id="levels",name="色階 1",role=LayerRole.ADJUSTMENT,adjustment=levels,visible=false,mask=LayerMask(surface=maskRef))))
        try {
            for(format in listOf(RasterFileFormat.PSD,RasterFileFormat.PSB)) {
                val file=File(context.cacheDir,"adjust-roundtrip.${format.extension}")
                try {
                    assets.exportPageRaster(page,Uri.fromFile(file),PageRasterExportOptions(64,64,false,format))
                    val restored=assets.importArtwork(Uri.fromFile(file),file.name).pages.single()
                    assertEquals(listOf("Base","色調曲線 1","色階 1"),restored.layers.map { it.name })
                    restored.layers[1].let { assertEquals(LayerRole.ADJUSTMENT,it.role); assertEquals(curves,it.adjustment); assertTrue(it.clippedToBelow); assertNull(it.rasterTileSurface) }
                    restored.layers[2].let { assertEquals(levels,it.adjustment); assertFalse(it.visible)
                        val alpha=assets.loadMaskTileSurface(requireNotNull(it.mask?.surface)).snapshot()
                        assertEquals(0,alpha.alphaAt(10,10)); assertEquals(255,alpha.alphaAt(10,50)) }
                    assertEquals(assets.renderPageCompositeSurface(page,64,64).pixelAt(40,40),assets.renderPageCompositeSurface(restored,64,64).pixelAt(40,40))
                } finally { file.delete() }
            }
            val posterized=page.copy(layers=page.layers+InkLayer(name="Posterize",role=LayerRole.ADJUSTMENT,adjustment=LayerAdjustment(kind=LayerAdjustmentKind.POSTERIZE)))
            val file=File(context.cacheDir,"adjust-refused.psd")
            try { assertTrue(runCatching { assets.exportPageRaster(posterized,Uri.fromFile(file),PageRasterExportOptions(64,64,false,RasterFileFormat.PSD)) }.isFailure) } finally { file.delete() }
        } finally { assets.releaseRasterTileReservation(ref) }
    }
}
