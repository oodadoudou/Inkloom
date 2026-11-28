package app.inkloom.document

/** Actual file encodings; layered PNG is an explicit ZIP containing stack.xml and PNGs. */
enum class RasterFileFormat(val extension: String, val mime: String, val label: String) {
    PNG("png", "image/png", "PNG"), JPEG("jpg", "image/jpeg", "JPEG"),
    /** Lossless at quality 100, lossy below; keeps transparency, as CSP's WebP export. */
    WEBP("webp", "image/webp", "WebP"),
    BMP("bmp", "image/bmp", "BMP"),
    /** Truevision Targa, uncompressed; transparent without paper. */
    TARGA("tga", "image/x-tga", "Targa"),
    TIFF("tif", "image/tiff", "TIFF"), CMYK_TIFF("tif", "image/tiff", "CMYK TIFF"), OPEN_RASTER("ora", "image/openraster", "OpenRaster"),
    PSD("psd", "image/vnd.adobe.photoshop", "PSD"),
    /** Photoshop's large document format: 8-byte lengths, for files past PSD's 2 GB and 30 000 px. */
    PSB("psb", "image/vnd.adobe.photoshop", "PSB"),
    /** Clip Studio Paint's own format (IANA image/vnd.clip). */
    CLIP("clip", "image/vnd.clip", "Clip Studio"),
    LAYERED_PNG("layers.zip", "application/zip", "Layered PNG"),
    /** Pixel art only: layers, or an animation's frames with their times. */
    ASEPRITE("aseprite", "application/x-aseprite", "Aseprite"),
    /** Pixel art only: a Tiled map (.tmj) and its tileset image, zipped. */
    TILED("tiled.zip", "application/zip", "Tiled map")
}
