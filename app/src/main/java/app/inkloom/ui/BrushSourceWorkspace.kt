package app.inkloom.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import app.inkloom.brushpresetv5.*
import java.io.File
import java.util.UUID

/** Owns only images created by this editor. Imported originals are never writable targets. */
internal class BrushSourceWorkspace(private val context:Context): AutoCloseable {
    private val created=mutableSetOf<File>()
    private var retained=setOf<String>()
    private var closed=false
    /** Keeps the images [preset] uses; every saved state keeps its own, so version history can return to it. */
    @Synchronized fun retain(preset:BrushPresetV5) { retained=retained+paths(preset) }
    @Synchronized override fun close() { closed=true;created.filter { it.path !in retained }.forEach(File::delete) }
    /**
     * Sources are named by the SHA-256 of their PNG bytes, so the same image is stored once however
     * often it is imported, generated or edited back to. Only files this session created are removed
     * when it closes unsaved; a file that already existed may belong to another brush.
     */
    @Synchronized private fun write(bitmap:Bitmap):String {
        check(!closed)
        val dir=File(context.filesDir,"brush-sources").apply { mkdirs() }
        val bytes=pngBytes(bitmap)
        val file=File(dir,fileName(bytes))
        if(!file.isFile) {
            val partial=File(dir,"${file.name}.${UUID.randomUUID()}.part")
            partial.writeBytes(bytes)
            check(partial.renameTo(file) || file.isFile) { "Could not save the source image" }
            partial.delete()
            created += file
        }
        return file.path
    }
    fun import(uri:Uri):String {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,bounds) }
        require(bounds.outWidth>0 && bounds.outHeight>0) { "Unreadable image / 无法读取图片" }
        val options=BitmapFactory.Options().apply { inSampleSize=1 }
        while(maxOf(bounds.outWidth,bounds.outHeight)/options.inSampleSize>2048) options.inSampleSize*=2
        val bitmap=context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,options) }
            ?: error("Unreadable image / 无法读取图片")
        return try { write(bitmap) } finally { bitmap.recycle() }
    }
    /** A copy of a built-in original source, generated on the device. */
    fun builtIn(source:BuiltInBrushSource):String {
        val bitmap=builtInBitmap(source)
        return try { write(bitmap) } finally { bitmap.recycle() }
    }
    fun transform(path:String,operation:SourceImageOperation):String {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true };BitmapFactory.decodeFile(path,bounds)
        val options=BitmapFactory.Options().apply { inSampleSize=1 }
        while(maxOf(bounds.outWidth,bounds.outHeight)/options.inSampleSize>2048) options.inSampleSize*=2
        val bitmap=BitmapFactory.decodeFile(path,options) ?: error("Source unavailable / 来源图案不可用")
        var result:Bitmap?=null
        return try {
            result=when(operation) {
                SourceImageOperation.ROTATE -> Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,Matrix().apply{postRotate(90f)},false)
                SourceImageOperation.TRIM, SourceImageOperation.SQUARE -> {
                    val pixels=IntArray(bitmap.width*bitmap.height).also { bitmap.getPixels(it,0,bitmap.width,0,0,bitmap.width,bitmap.height) }
                    val source=SourcePixels(bitmap.width,bitmap.height,pixels)
                    val edited=if(operation==SourceImageOperation.TRIM) BrushSourceImages.trimmed(source) else BrushSourceImages.squared(source)
                    Bitmap.createBitmap(edited.argb,edited.width,edited.height,Bitmap.Config.ARGB_8888)
                }
                else -> process(bitmap,operation)
            }
            write(result)
        } finally { if(result!==bitmap) result?.recycle();bitmap.recycle() }
    }
    companion object {
        private val builtInNames=java.util.concurrent.ConcurrentHashMap<BuiltInBrushSource,String>()
        private fun builtInBitmap(source:BuiltInBrushSource):Bitmap {
            val image=BrushSourceImages.generate(source)
            return Bitmap.createBitmap(image.argb,image.width,image.height,Bitmap.Config.ARGB_8888)
        }
        private fun pngBytes(bitmap:Bitmap):ByteArray = java.io.ByteArrayOutputStream().use { out -> require(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)); out.toByteArray() }
        private fun fileName(bytes:ByteArray)="source-${contentHash(bytes)}.png"
        /** The file name [builtIn] stores [source] under, without storing it; slow the first time, so call it off the main thread. */
        fun builtInName(source:BuiltInBrushSource):String = builtInNames.getOrPut(source) {
            val bitmap=builtInBitmap(source)
            try { fileName(pngBytes(bitmap)) } finally { bitmap.recycle() }
        }
        /** The built-in original stored at [path], if it is one. */
        fun builtInAt(path:String?,grain:Boolean):BuiltInBrushSource? {
            val name=path?.let { File(it).name }?.takeIf { it.startsWith("source-") } ?: return null
            return BuiltInBrushSource.entries.firstOrNull { it.grain==grain && builtInName(it)==name }
        }
        fun contentHash(bytes:ByteArray):String = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        fun paths(p:BrushPresetV5):List<String> = p.tipTexture?.let { it.assetPaths.ifEmpty { listOfNotNull(it.assetPath) } }.orEmpty()+listOfNotNull(p.textureGrain?.assetPath)+p.dual?.tipAssetPaths.orEmpty()+listOfNotNull(p.dual?.textureGrain?.assetPath)+app.inkloom.brushpresetv5.BrushMaterials.assetPaths(p)
        fun replace(p:BrushPresetV5,role:BrushSourceRole,path:String,index:Int=0):BrushPresetV5 {
            fun replaced(paths:List<String>):List<String> = paths.toMutableList().apply { if(index in indices) set(index,path) else add(path) }
            return when(role) {
                BrushSourceRole.SHAPE -> {
                    val tip=p.tipTexture ?: TipTextureSettings()
                    val paths=replaced(tip.assetPaths.ifEmpty { listOfNotNull(tip.assetPath) })
                    p.copy(tipTexture=tip.copy(procedural=false,assetPath=paths.first(),assetPaths=paths))
                }
                BrushSourceRole.GRAIN -> p.copy(textureGrain=(p.textureGrain ?: TextureGrainSettings(path,density=1f)).copy(assetPath=path))
                BrushSourceRole.SECONDARY_SHAPE -> p.copy(dual=(p.dual ?: DualBrushSettings(listOf(path))).let { it.copy(tipAssetPaths=replaced(it.tipAssetPaths)) })
                BrushSourceRole.SECONDARY_GRAIN -> p.copy(dual=requireNotNull(p.dual).let { it.copy(textureGrain=(it.textureGrain ?: TextureGrainSettings(path,density=1f)).copy(assetPath=path)) })
            }
        }
        private fun process(bitmap:Bitmap,operation:SourceImageOperation):Bitmap {
            val w=bitmap.width;val h=bitmap.height;val pixels=IntArray(w*h);bitmap.getPixels(pixels,0,w,0,0,w,h)
            if(operation==SourceImageOperation.INVERT) {
                val transparent=pixels.any { it ushr 24 != 255 }
                for(i in pixels.indices) pixels[i]=if(transparent) ((255-(pixels[i] ushr 24)) shl 24) else pixels[i] xor 0x00ffffff
            } else {
                // Symmetric edge blending makes opposite edges equal without a hard seam.
                val original=pixels.copyOf();val band=maxOf(1,minOf(w,h)/8)
                fun blend(a:Int,b:Int,t:Float):Int { var out=0;for(shift in listOf(0,8,16,24)) out=out or ((((a ushr shift and 255)*(1f-t)+(b ushr shift and 255)*t).toInt()) shl shift);return out }
                for(y in 0 until h) for(x in 0 until w) {
                    val d=minOf(x,w-1-x)
                    if(d<band) pixels[y*w+x]=blend(original[y*w+x],original[y*w+w-1-x],.5f*(1f-d.toFloat()/band))
                }
                pixels.copyInto(original)
                for(y in 0 until h) for(x in 0 until w) {
                    val d=minOf(y,h-1-y)
                    if(d<band) pixels[y*w+x]=blend(original[y*w+x],original[(h-1-y)*w+x],.5f*(1f-d.toFloat()/band))
                }
            }
            return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }
}
internal enum class BrushSourceRole { SHAPE,GRAIN,SECONDARY_SHAPE,SECONDARY_GRAIN }
internal enum class SourceImageOperation { ROTATE,INVERT,REPEAT,TRIM,SQUARE }
