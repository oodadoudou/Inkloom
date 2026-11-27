package app.inkloom.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.brushpresetv5.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The images (or generated tip) a role of [preset] uses, in order. */
internal fun sourcePaths(preset: BrushPresetV5, role: BrushSourceRole): List<String> = when (role) {
    BrushSourceRole.SHAPE -> BrushSourceEdits.tipPaths(preset)
    BrushSourceRole.GRAIN -> listOfNotNull(preset.textureGrain?.assetPath)
    BrushSourceRole.SECONDARY_SHAPE -> preset.dual?.tipAssetPaths.orEmpty()
    BrushSourceRole.SECONDARY_GRAIN -> listOfNotNull(preset.dual?.textureGrain?.assetPath)
}

/**
 * The tip or texture picker: the sources in use as tiles (a tip sequence can be reordered by
 * dragging), icon edits for the selected one, and a grid of thumbnails to pick from. [initialIndex]
 * selects a tile of a sequence; one past the end adds a new image.
 */
@Composable
internal fun BrushSourceEditor(preset:BrushPresetV5,role:BrushSourceRole,workspace:BrushSourceWorkspace,language:UiLanguage,
    onDismiss:()->Unit,onApply:(BrushPresetV5)->Unit,initialIndex:Int=0) {
    fun tr(en:String,zh:String)=language.text(en,zh)
    var draft by remember { mutableStateOf(preset) }
    var index by remember { mutableIntStateOf(initialIndex.coerceIn(0,sourcePaths(preset,role).size)) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val scope=rememberCoroutineScope()
    val grain=role.grain
    fun paths()=sourcePaths(draft,role)
    // Brush-tip materials from the material library can be picked like the built-in sources.
    val context=androidx.compose.ui.platform.LocalContext.current
    val tipMaterials=remember(context) { app.inkloom.document.MaterialStore(context.filesDir).list()
        .filter { it.kind==app.inkloom.document.MaterialKind.BRUSH_TIP && it.imageAssetPath!=null }.map { it.name to it.imageAssetPath!! } }
    // "Add" points past the last image; a failed add points back at a real one.
    fun settle() { index=index.coerceAtMost((paths().size-1).coerceAtLeast(0)) }
    fun accept(candidate:BrushPresetV5) {
        require(candidate.identity.family != BrushFamily.AIRBRUSH) { "Airbrush image sources are not supported / 喷枪暂不支持图片来源" }
        val resolution=BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(candidate))
        require(resolution==BrushExecutionCapabilityResolution.Supported) { "${tr("Unsupported combination", "不支持此组合")}: $resolution" }
        draft=candidate
    }
    fun edit(operation:()->String) {
        busy=true;failure=null
        scope.launch {
            try {
                val path=withContext(Dispatchers.IO) {
                    val result=operation()
                    if(!grain) {
                        val mask=app.inkloom.engine.v5.material.AndroidBrushTipMaskDecoder.decode(app.inkloom.engine.v5.material.BrushTipMaskRequest(result,1f))
                        require(mask!=null && mask.maximumCoverage>0f) { "Empty shape / 笔尖图案为空" }
                    }
                    result
                }
                accept(BrushSourceWorkspace.replace(draft,role,path,index))
            } catch(e:Exception) { failure=e.message ?: tr("Could not edit source", "无法编辑来源") }
            finally { busy=false; settle() }
        }
    }
    fun generate(kind:ProceduralTipKind) {
        failure=null
        try { accept(BrushSourceEdits.withGeneratedTip(draft,kind)) } catch(e:Exception) { failure=e.message ?: tr("Could not edit source", "无法编辑来源") }
        index=0
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) edit { workspace.import(uri) } else settle()
    }
    StudioDialog(onDismissRequest={if(!busy)onDismiss()},title={Text(role.localizedLabel(language))},
        text={Column(Modifier.dialogContentWidth(440.dp).heightIn(max=600.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            val sequence=!grain && paths().isNotEmpty()
            BrushSourceStrip(draft,role,language,selected=index,onSelect={index=it},enabled=!busy,
                onMove=if(sequence) { from,to -> draft=BrushSourceEdits.moveTip(draft,role==BrushSourceRole.SECONDARY_SHAPE,from,to);index=to } else null,
                onAdd=if(sequence || role==BrushSourceRole.SECONDARY_SHAPE) ({ index=paths().size }) else null)
            val current=paths().getOrNull(index)
            BrushSourceTransforms(grain,!busy && current!=null,language) { operation -> current?.let { path -> edit { workspace.transform(path,operation) } } }
            if(grain && current!=null) BrushSourceTilingCheck(current,language)
            HorizontalDivider()
            BrushSourceGrid(draft,role,current,language,!busy,onImport={picker.launch(arrayOf("image/*"))},
                onBuiltIn={ source -> edit { workspace.builtIn(source) } },onGenerated=::generate,
                materials=tipMaterials,onMaterial={ path -> edit { workspace.import(android.net.Uri.fromFile(java.io.File(path))) } })
            if(role==BrushSourceRole.SHAPE && paths().isNotEmpty()) AlphaThreshold(draft,!busy,language) { draft=it }
            if(busy) CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp)
            failure?.let { Text(it,color=MaterialTheme.colorScheme.error,fontSize=13.sp) }
        }},
        confirmButton={TextButton(enabled=!busy && failure==null,onClick={onApply(draft)}){Text(tr("Apply","应用"))}},
        dismissButton={TextButton(enabled=!busy,onClick=onDismiss){Text(tr("Cancel","取消"))}})
}

@Composable
private fun AlphaThreshold(draft:BrushPresetV5,enabled:Boolean,language:UiLanguage,onChange:(BrushPresetV5)->Unit) {
    val tip=draft.tipTexture ?: TipTextureSettings()
    val label=language.text("Alpha threshold","透明度阈值")
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),fontSize=13.sp)
        Switch(tip.alphaThreshold!=null,{ on -> onChange(draft.copy(tipTexture=tip.copy(alphaThreshold=if(on) .5f else null))) },
            Modifier.semantics { contentDescription=label },enabled=enabled)
    }
    tip.alphaThreshold?.let { value -> Slider(value,{ onChange(draft.copy(tipTexture=tip.copy(alphaThreshold=it))) },enabled=enabled) }
}

/** A paper texture repeated 3 × 3, so seams where it tiles are visible before it is applied. */
@Composable
private fun BrushSourceTilingCheck(path:String,language:UiLanguage) {
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,path) {
        value=withContext(Dispatchers.IO) {
            runCatching {
                val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                android.graphics.BitmapFactory.decodeFile(path,bounds)
                val options=android.graphics.BitmapFactory.Options().apply { inSampleSize=1 }
                while(maxOf(bounds.outWidth,bounds.outHeight)/options.inSampleSize>256) options.inSampleSize*=2
                android.graphics.BitmapFactory.decodeFile(path,options)?.asImageBitmap()
            }.getOrNull()
        }
    }
    androidx.compose.foundation.Canvas(Modifier.size(144.dp).clip(RoundedCornerShape(8.dp))
        .semantics { contentDescription=language.text("Tiling check","平铺检查") }) {
        val tile=image ?: return@Canvas
        val side=size.minDimension/3f
        for(row in 0 until 3) for(column in 0 until 3) drawImage(tile,dstOffset=androidx.compose.ui.unit.IntOffset((column*side).toInt(),(row*side).toInt()),
            dstSize=androidx.compose.ui.unit.IntSize(side.toInt()+1,side.toInt()+1))
    }
}
