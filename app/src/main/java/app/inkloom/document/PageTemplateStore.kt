package app.inkloom.document

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class PageTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val width: Float = DEFAULT_PAGE_WIDTH,
    val height: Float = DEFAULT_PAGE_HEIGHT,
    val background: PageBackground,
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class NotebookCoverTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val assetPath: String,
)

@Serializable
data class PageTemplateLibrary(
    val customTemplates: List<PageTemplate> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val notebookDefaults: Map<String, String> = emptyMap(),
    val notebookPaperColors: Map<String, Long> = emptyMap(),
    val customCovers: List<NotebookCoverTemplate> = emptyList(),
) {
    fun allTemplates(): List<PageTemplate> = PageTemplateCatalog.builtIns + customTemplates
    fun template(id: String?): PageTemplate? = id?.let { wanted -> allTemplates().firstOrNull { it.id == wanted } }
    fun defaultFor(documentId: String): PageTemplate = PageTemplateOperations.withPaperColor(
        template(notebookDefaults[documentId]) ?: PageTemplateCatalog.blank,
        notebookPaperColors[documentId],
    )
}

data class PaperColorOption(val id: String, val colorArgb: Long)

object PaperColorCatalog {
    const val WHITE = 0xFFFFFFFF
    const val WARM_IVORY = 0xFFFFFBF2
    const val SOFT_GREEN = 0xFFF2F7F0
    const val SOFT_BLUE = 0xFFF1F6FA
    const val SOFT_GRAY = 0xFFF3F3F1

    val options: List<PaperColorOption> = listOf(
        PaperColorOption("white", WHITE),
        PaperColorOption("warm-ivory", WARM_IVORY),
        PaperColorOption("soft-green", SOFT_GREEN),
        PaperColorOption("soft-blue", SOFT_BLUE),
        PaperColorOption("soft-gray", SOFT_GRAY),
    )

    fun normalize(colorArgb: Long?): Long? = colorArgb?.takeIf { color ->
        color in 0L..0xFFFFFFFFL && (color ushr 24) == 0xFFL
    }
}

object PageTemplateCatalog {
    const val WEBTOON_ID = "builtin-webtoon"
    const val WEBTOON_WIDTH = 800f
    const val WEBTOON_PAGE_HEIGHT = 1280f

    /** CSP's webtoon canvas as a notebook preset: narrow, tall pages that run on as one strip. */
    val webtoon: PageTemplate = PageTemplate(id = WEBTOON_ID, name = "Webtoon", width = WEBTOON_WIDTH, height = WEBTOON_PAGE_HEIGHT,
        background = PageBackground.Paper(pattern = PaperPattern.PLAIN), createdAt = 0L)

    private val papers: List<PageTemplate> = PaperPattern.entries.flatMap { pattern ->
        val densities = if (pattern == PaperPattern.PLAIN) listOf(PaperDensity.DENSE)
            else listOf(PaperDensity.MEDIUM, PaperDensity.DENSE, PaperDensity.SPACIOUS)
        densities.map { density ->
            val suffix = if (density == PaperDensity.DENSE) "" else "-${density.name.lowercase()}"
            PageTemplate(
                id = "builtin-${pattern.name.lowercase()}$suffix",
                name = pattern.name.lowercase().replaceFirstChar(Char::uppercase),
                background = PageBackground.Paper(pattern = pattern, density = density),
                createdAt = 0L,
            )
        }
    }
    val builtIns: List<PageTemplate> = papers + webtoon
    val blank: PageTemplate = builtIns.first { it.background == PageBackground.Paper(pattern = PaperPattern.PLAIN) }
    fun isBuiltIn(id: String): Boolean = builtIns.any { it.id == id }
}

object PageTemplateOperations {
    fun customPaper(name: String, width: Int, height: Int, background: PageBackground.Paper): PageTemplate? {
        if (width !in 32..20_000 || height !in 32..20_000 || name.isBlank()) return null
        return PageTemplate(name = name.trim().take(MAX_TEMPLATE_NAME_LENGTH), width = width.toFloat(), height = height.toFloat(), background = background)
    }

    fun withPaperColor(template: PageTemplate, colorArgb: Long?): PageTemplate {
        val color = PaperColorCatalog.normalize(colorArgb) ?: return template
        val paper = template.background as? PageBackground.Paper ?: return template
        return template.copy(background = paper.copy(colorArgb = color))
    }

    fun newPage(template: PageTemplate, title: String): InkPage = InkPage(
        title = title,
        width = template.width,
        height = template.height,
        background = template.background,
    )

    /** A blank single page like [source]: its size (half a spread's) and resolution, on its paper. */
    fun newBlankPageBeside(source: InkPage, title: String): InkPage = InkPage(
        title = title,
        width = if (source.spread) (source.width / 2f).let { kotlin.math.round(it) } else source.width,
        height = source.height,
        dpi = source.dpi,
        background = source.background as? PageBackground.Paper ?: PageBackground.Paper(),
    )

    /** Existing page content keeps its coordinate system, and the page its crop; an empty page adopts the template dimensions. */
    fun apply(page: InkPage, template: PageTemplate): InkPage {
        val empty = page.layers.none { layer ->
            layer.rasterTileSurface != null
        } && page.elements.isEmpty()
        return page.copy(
            width = if (empty) template.width else page.width,
            height = if (empty) template.height else page.height,
            background = template.background,
            backgroundRotationQuarterTurns = 0,
            pdfTextBlocks = emptyList(),
            pdfTextIndexVersion = 0,
            pdfGotoLinks = emptyList(),
            pdfLinkIndexVersion = 0,
        )
    }

    fun applyToPages(pages: List<InkPage>, pageIds: Set<String>, template: PageTemplate): List<InkPage> {
        if (pageIds.isEmpty()) return pages
        return pages.map { page -> if (page.id in pageIds) apply(page, template) else page }
    }

    fun fromPage(page: InkPage, name: String): PageTemplate = PageTemplate(
        name = name.trim().take(MAX_TEMPLATE_NAME_LENGTH).ifBlank { "My template" },
        width = page.width,
        height = page.height,
        background = page.background,
    )
}

class PageTemplateStore(private val root: File) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        classDiscriminator = "type"
        encodeDefaults = true
    }
    private val file = File(root, "page-templates.json")

    @Synchronized
    fun load(): PageTemplateLibrary {
        val decoded = file.takeIf(File::isFile)?.let { source ->
            runCatching { json.decodeFromString<PageTemplateLibrary>(source.readText()) }.getOrNull()
        } ?: PageTemplateLibrary()
        return sanitize(decoded)
    }

    @Synchronized
    fun save(library: PageTemplateLibrary): PageTemplateLibrary = sanitize(library).also { safe ->
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, ".${file.name}.tmp")
        temporary.writeText(json.encodeToString(safe))
        if (!temporary.renameTo(file)) {
            file.writeText(temporary.readText())
            temporary.delete()
        }
    }

    @Synchronized
    fun add(templates: List<PageTemplate>): PageTemplateLibrary {
        if (templates.isEmpty()) return load()
        val current = load()
        return save(current.copy(customTemplates = (current.customTemplates + templates).distinctBy(PageTemplate::id)))
    }

    @Synchronized
    fun addCover(cover: NotebookCoverTemplate): PageTemplateLibrary {
        val current = load()
        require(cover.name.isNotBlank() && cover.assetPath.isNotBlank() && cover.id.isNotBlank())
        require(current.customCovers.size < MAX_CUSTOM_TEMPLATES) { "Cover library is full" }
        require(current.customCovers.none { it.id == cover.id }) { "Cover already exists" }
        return save(current.copy(customCovers = current.customCovers + cover))
    }

    @Synchronized
    fun deleteCover(coverId: String): PageTemplateLibrary = load().let { current ->
        save(current.copy(customCovers = current.customCovers.filterNot { it.id == coverId }))
    }

    @Synchronized
    fun toggleFavorite(templateId: String): PageTemplateLibrary {
        val current = load()
        if (current.template(templateId) == null) return current
        val favorites = current.favoriteIds.toMutableSet().apply { if (!add(templateId)) remove(templateId) }
        return save(current.copy(favoriteIds = favorites))
    }

    @Synchronized
    fun setNotebookDefault(documentId: String, templateId: String?): PageTemplateLibrary {
        val current = load()
        val defaults = current.notebookDefaults.toMutableMap()
        if (templateId == null || current.template(templateId) == null) defaults.remove(documentId) else defaults[documentId] = templateId
        return save(current.copy(notebookDefaults = defaults))
    }

    /** A duplicated notebook starts with the original's default page template and paper colour. */
    @Synchronized
    fun copyNotebookSettings(fromDocumentId: String, toDocumentId: String): PageTemplateLibrary {
        val current = load()
        val defaults = current.notebookDefaults[fromDocumentId]?.let { current.notebookDefaults + (toDocumentId to it) } ?: current.notebookDefaults
        val colors = current.notebookPaperColors[fromDocumentId]?.let { current.notebookPaperColors + (toDocumentId to it) } ?: current.notebookPaperColors
        return save(current.copy(notebookDefaults = defaults, notebookPaperColors = colors))
    }

    @Synchronized
    fun setNotebookPaperColor(documentId: String, colorArgb: Long?): PageTemplateLibrary {
        val current = load()
        val colors = current.notebookPaperColors.toMutableMap()
        PaperColorCatalog.normalize(colorArgb)?.let { colors[documentId] = it } ?: colors.remove(documentId)
        return save(current.copy(notebookPaperColors = colors))
    }

    @Synchronized
    fun delete(templateId: String): PageTemplateLibrary {
        if (PageTemplateCatalog.isBuiltIn(templateId)) return load()
        val current = load()
        return save(current.copy(
            customTemplates = current.customTemplates.filterNot { it.id == templateId },
            favoriteIds = current.favoriteIds - templateId,
            notebookDefaults = current.notebookDefaults.filterValues { it != templateId },
        ))
    }

    private fun sanitize(source: PageTemplateLibrary): PageTemplateLibrary {
        val custom = source.customTemplates.asSequence()
            .filterNot { PageTemplateCatalog.isBuiltIn(it.id) }
            .filter(::isValid)
            .distinctBy(PageTemplate::id)
            .take(MAX_CUSTOM_TEMPLATES)
            .map { it.copy(name = it.name.trim().take(MAX_TEMPLATE_NAME_LENGTH)) }
            .toList()
        val ids = (PageTemplateCatalog.builtIns.map(PageTemplate::id) + custom.map(PageTemplate::id)).toSet()
        return PageTemplateLibrary(
            customTemplates = custom,
            customCovers = source.customCovers.filter { it.id.isNotBlank() && it.name.isNotBlank() && it.assetPath.isNotBlank() }
                .distinctBy(NotebookCoverTemplate::id).take(MAX_CUSTOM_TEMPLATES)
                .map { it.copy(name = it.name.trim().take(MAX_TEMPLATE_NAME_LENGTH)) },
            favoriteIds = source.favoriteIds.filterTo(linkedSetOf()) { it in ids },
            notebookDefaults = source.notebookDefaults.entries.asSequence()
                .filter { (documentId, templateId) -> documentId.isNotBlank() && templateId in ids }
                .take(MAX_NOTEBOOK_DEFAULTS)
                .associate { it.toPair() },
            notebookPaperColors = source.notebookPaperColors.entries.asSequence()
                .mapNotNull { (documentId, color) ->
                    PaperColorCatalog.normalize(color)?.takeIf { documentId.isNotBlank() }?.let { documentId to it }
                }
                .take(MAX_NOTEBOOK_DEFAULTS)
                .associate { it },
        )
    }

    private fun isValid(template: PageTemplate): Boolean = template.id.isNotBlank() &&
        template.name.isNotBlank() && template.width.isFinite() && template.height.isFinite() &&
        template.width in MIN_PAGE_DIMENSION..MAX_PAGE_DIMENSION && template.height in MIN_PAGE_DIMENSION..MAX_PAGE_DIMENSION &&
        when (val background = template.background) {
            is PageBackground.Paper -> true
            is PageBackground.Image -> background.assetPath.isNotBlank()
            is PageBackground.Pdf -> background.assetPath.isNotBlank() && background.pageIndex >= 0
        }
}

private const val DEFAULT_PAGE_WIDTH = 1600f
private const val DEFAULT_PAGE_HEIGHT = 2263f
private const val MIN_PAGE_DIMENSION = 32f
private const val MAX_PAGE_DIMENSION = 20_000f
private const val MAX_CUSTOM_TEMPLATES = 200
private const val MAX_NOTEBOOK_DEFAULTS = 500
private const val MAX_TEMPLATE_NAME_LENGTH = 80
