package app.inkloom.model

import app.inkloom.importer.BrushRoleClassifier
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class BlendBlurBrushTest {
    @Test fun blurIsABlendToolPresetThatSoftensInPlace() {
        val blur = requireNotNull(SystemBrushCatalog.byId("system-blend-blur"))
        assertEquals("Blend", blur.groupName)
        assertEquals(BrushToolRole.SMUDGE, blur.toolBinding.role)
        assertEquals(BlendToolMode.BLUR, blur.toolBinding.blendMode)
        assertEquals(EditorTool.SMUDGE, BrushRoleClassifier.editorTool(blur))
        assertEquals(BlendToolMode.SMEAR, SystemBrushCatalog.byId("system-blend-smear")!!.toolBinding.blendMode)
    }

    @Test fun theBlendModeSurvivesStorageAndOlderRecordsSmear() {
        assertEquals(BlendToolMode.BLUR, BrushToolBinding.decode("SMUDGE", "PUSH", blend = "BLUR").blendMode)
        assertEquals(BlendToolMode.SMEAR, BrushToolBinding.decode("SMUDGE", "PUSH").blendMode)
        assertEquals(BlendToolMode.SMEAR, BrushToolBinding.decode("SMUDGE", "PUSH", blend = "UNKNOWN").blendMode)
        val json = Json { ignoreUnknownKeys = true }
        val binding = BrushToolBinding(BrushToolRole.SMUDGE, blendMode = BlendToolMode.BLUR)
        assertEquals(binding, json.decodeFromString(BrushToolBinding.serializer(), json.encodeToString(BrushToolBinding.serializer(), binding)))
        assertEquals(BlendToolMode.SMEAR, json.decodeFromString(BrushToolBinding.serializer(), """{"role":"SMUDGE"}""").blendMode)
    }
}
