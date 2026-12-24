#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>

// Kotlin Float expressions round after each operation. Do not fuse multiply/add here.
#pragma clang fp contract(off)

namespace {
float sample(const jbyte* alpha, int width, int height, float u, float v) {
    if (!(u >= 0.0f && u <= 1.0f && v >= 0.0f && v <= 1.0f)) return 0.0f;
    const float x = u * (width - 1), y = v * (height - 1);
    const int x0 = static_cast<int>(x), y0 = static_cast<int>(y);
    const int x1 = std::min(x0 + 1, width - 1), y1 = std::min(y0 + 1, height - 1);
    const float tx = x - x0, ty = y - y0;
    const float a = static_cast<std::uint8_t>(alpha[y0 * width + x0]);
    const float b = static_cast<std::uint8_t>(alpha[y0 * width + x1]);
    const float c = static_cast<std::uint8_t>(alpha[y1 * width + x0]);
    const float d = static_cast<std::uint8_t>(alpha[y1 * width + x1]);
    const float top = a + (b - a) * tx, bottom = c + (d - c) * tx;
    return (top + (bottom - top) * ty) * (1.0f / 255.0f);
}
float stamp_sample(const jbyte* alpha, int width, int height, float local_x, float local_y,
                   float radius_x, float radius_y, float cosine, float sine) {
    const float u = (local_x / radius_x + 1.0f) * 0.5f;
    const float v = (local_y / radius_y + 1.0f) * 0.5f;
    const float footprint = std::abs(cosine) + std::abs(sine);
    if (!(footprint > 0.0f)) return 0.0f;
    if (std::abs(local_x) <= radius_x - footprint * 0.5f &&
        std::abs(local_y) <= radius_y - footprint * 0.5f) return sample(alpha, width, height, u, v);
    auto overlap = [footprint](float position, float radius) {
        return std::max(0.0f, std::min(position + footprint * 0.5f, radius) -
            std::max(position - footprint * 0.5f, -radius)) / footprint;
    };
    const float area = overlap(local_x, radius_x) * overlap(local_y, radius_y);
    if (area <= 0.0f) return 0.0f;
    return sample(alpha, width, height, std::clamp(u, 0.0f, 1.0f), std::clamp(v, 0.0f, 1.0f)) * area;
}
bool valid_mask(JNIEnv* env, jbyteArray array, int width, int height) {
    return array != nullptr && width > 0 && height > 0 &&
        static_cast<std::int64_t>(width) * height <= env->GetArrayLength(array);
}
}

namespace {
constexpr float kFull = 65535.0f;
float laid(jshort stored) { return static_cast<std::uint16_t>(stored) / kFull; }
jshort stored(float value) {
    return static_cast<jshort>(static_cast<std::uint16_t>(static_cast<int>(std::clamp(value, 0.0f, 1.0f) * kFull + 0.5f)));
}
std::uint32_t premultiplied(std::uint32_t rgb, std::uint32_t alpha) {
    return (alpha << 24) | (((rgb >> 16 & 255) * alpha + 127) / 255 << 16) |
        (((rgb >> 8 & 255) * alpha + 127) / 255 << 8) | (((rgb & 255) * alpha + 127) / 255);
}
// StampPaintOp.raisedTo: the pixel brought up to alpha of the colour's own, its colour moved share of the way.
std::uint32_t raised_to(std::uint32_t destination, std::uint32_t color, float alpha, float share) {
    const int current = static_cast<int>(destination >> 24);
    const int target = std::max(current, std::clamp(static_cast<int>((color >> 24) * alpha + 0.5f), 0, 255));
    if (target == 0) return destination;
    const float weight = current == 0 ? 1.0f : std::clamp(share, 0.0f, 1.0f);
    auto channel = [&](int shift) -> std::uint32_t {
        const auto source = color >> shift & 255;
        if (weight >= 1.0f) return source;
        const float old = std::min((destination >> shift & 255) * 255.0f / current, 255.0f);
        return static_cast<std::uint32_t>(std::clamp(static_cast<int>(old + (source - old) * weight + 0.5f), 0, 255));
    };
    return premultiplied(channel(16) << 16 | channel(8) << 8 | channel(0), static_cast<std::uint32_t>(target));
}
}

// One dab onto the stroke's 16-bit paint, filling it toward the ceiling. With pixels, each is drawn at once in
// the dab's own colour, for strokes whose dabs differ; else nativeDrawStrokePaint draws the tile afterwards.
extern "C" JNIEXPORT jboolean JNICALL
Java_app_inkloom_engine_v5_tools_NativeRasterOps_nativeDepositStrokePaint(
    JNIEnv* env, jobject, jshortArray paint_array, jintArray pixel_array, jint color,
    jint stride, jint tile_left, jint tile_top, jint left, jint top, jint right, jint bottom,
    jfloat center_x, jfloat center_y, jfloat radius_x, jfloat radius_y,
    jfloat cosine, jfloat sine, jfloat deposited_alpha, jfloat ceiling,
    jbyteArray tip_array, jint tip_width, jint tip_height,
    jbyteArray grain_array, jint grain_width, jint grain_height,
    jfloat grain_density, jfloat grain_cosine, jfloat grain_sine,
    jfloat grain_wavelength, jfloat grain_wavelength_y, jfloat grain_movement, jfloat grain_phase_x, jfloat grain_phase_y) {
    if (paint_array == nullptr || stride <= 0 ||
        static_cast<std::int64_t>(stride) * stride > env->GetArrayLength(paint_array) ||
        (pixel_array != nullptr && static_cast<std::int64_t>(stride) * stride > env->GetArrayLength(pixel_array)) ||
        left < tile_left || top < tile_top || right <= left || bottom <= top ||
        static_cast<std::int64_t>(right) - tile_left > stride ||
        static_cast<std::int64_t>(bottom) - tile_top > stride ||
        !(radius_x > 0.0f && radius_y > 0.0f) ||
        !valid_mask(env, tip_array, tip_width, tip_height) ||
        (grain_array != nullptr && (!valid_mask(env, grain_array, grain_width, grain_height) ||
            !(grain_wavelength > 0.0f && grain_wavelength_y > 0.0f)))) return JNI_FALSE;
    for (float value : {center_x, center_y, radius_x, radius_y, cosine, sine, deposited_alpha, ceiling,
        grain_density, grain_cosine, grain_sine, grain_wavelength, grain_wavelength_y, grain_movement, grain_phase_x, grain_phase_y}) {
        if (!std::isfinite(value)) return JNI_FALSE;
    }
    // One bounded tile ROI only. Validation is complete before pinning; inside the critical
    // region there are no allocations, blocking operations or JNI calls except nested pin/release.
    // Avoid copying immutable tip/grain arrays again for every stamp that intersects a tile.
    jbyte* tip = static_cast<jbyte*>(env->GetPrimitiveArrayCritical(tip_array, nullptr));
    jbyte* grain = tip == nullptr || grain_array == nullptr ? nullptr :
        static_cast<jbyte*>(env->GetPrimitiveArrayCritical(grain_array, nullptr));
    const bool masks = tip != nullptr && (grain_array == nullptr || grain != nullptr);
    jshort* paint = masks ? static_cast<jshort*>(env->GetPrimitiveArrayCritical(paint_array, nullptr)) : nullptr;
    jint* pixels = paint == nullptr || pixel_array == nullptr ? nullptr :
        static_cast<jint*>(env->GetPrimitiveArrayCritical(pixel_array, nullptr));
    const bool ready = paint != nullptr && (pixel_array == nullptr || pixels != nullptr);
    if (ready) for (int y = top; y < bottom; ++y) for (int x = left; x < right; ++x) {
        const int index = (y - tile_top) * stride + x - tile_left;
        const float before = laid(paint[index]);
        // Most of a brush's dab lies on paint the stroke has already laid in full.
        if (pixels == nullptr && before >= ceiling) continue;
        const float px = x + 0.5f, py = y + 0.5f;
        const float dx = px - center_x, dy = py - center_y;
        const float local_x = cosine * dx + sine * dy;
        const float local_y = -sine * dx + cosine * dy;
        float coverage = stamp_sample(tip, tip_width, tip_height, local_x, local_y,
            radius_x, radius_y, cosine, sine) * deposited_alpha;
        if (coverage <= 0.0f) continue;
        if (grain != nullptr) {
            const float gx = px - center_x * (1.0f - grain_movement);
            const float gy = py - center_y * (1.0f - grain_movement);
            const float rx = grain_cosine * gx + grain_sine * gy;
            const float ry = -grain_sine * gx + grain_cosine * gy;
            const float u = rx / grain_wavelength + grain_phase_x;
            const float v = ry / grain_wavelength_y + grain_phase_y;
            const float sampled = sample(grain, grain_width, grain_height,
                u - std::floor(u), v - std::floor(v));
            coverage *= 1.0f - grain_density + sampled * grain_density;
        }
        // transferredCoverage's own rounding for a uniform glaze.
        coverage = std::clamp(1.0f - (1.0f - std::clamp(coverage, 0.0f, 1.0f)), 0.0f, 1.0f);
        if (coverage <= 0.0f) continue;
        const float after = before >= ceiling ? before : before + (ceiling - before) * coverage;
        paint[index] = stored(after);
        if (pixels != nullptr && after > 0.0f) pixels[index] = static_cast<jint>(raised_to(
            static_cast<std::uint32_t>(pixels[index]), static_cast<std::uint32_t>(color), after, coverage * ceiling / after));
    }
    if (pixels != nullptr) env->ReleasePrimitiveArrayCritical(pixel_array, pixels, 0);
    if (paint != nullptr) env->ReleasePrimitiveArrayCritical(paint_array, paint, 0);
    if (grain != nullptr) env->ReleasePrimitiveArrayCritical(grain_array, grain, JNI_ABORT);
    if (tip != nullptr) env->ReleasePrimitiveArrayCritical(tip_array, tip, JNI_ABORT);
    return ready ? JNI_TRUE : JNI_FALSE;
}

// Draws a stroke of one colour from its 16-bit paint, rounding to 8 bits this once.
extern "C" JNIEXPORT jboolean JNICALL
Java_app_inkloom_engine_v5_tools_NativeRasterOps_nativeDrawStrokePaint(
    JNIEnv* env, jobject, jshortArray paint_array, jintArray pixel_array, jint stride,
    jint left, jint top, jint right, jint bottom, jint color, jboolean erase) {
    const auto required = static_cast<std::int64_t>(stride) * stride;
    if (paint_array == nullptr || pixel_array == nullptr || stride <= 0 || left < 0 || top < 0 ||
        right <= left || bottom <= top || right > stride || bottom > stride ||
        required > env->GetArrayLength(paint_array) || required > env->GetArrayLength(pixel_array)) return JNI_FALSE;
    jshort* paint = static_cast<jshort*>(env->GetPrimitiveArrayCritical(paint_array, nullptr));
    if (paint == nullptr) return JNI_FALSE;
    jint* pixels = static_cast<jint*>(env->GetPrimitiveArrayCritical(pixel_array, nullptr));
    if (pixels != nullptr) {
        const auto rgb = static_cast<std::uint32_t>(color);
        const float full = erase ? 255.0f : static_cast<float>(rgb >> 24);
        for (int y = top; y < bottom; ++y) for (int index = y * stride + left; index < y * stride + right; ++index) {
            const auto alpha = static_cast<std::uint32_t>(full * laid(paint[index]) + 0.5f);
            pixels[index] = static_cast<jint>(erase ? alpha * 0x01010101u : premultiplied(rgb, alpha));
        }
        env->ReleasePrimitiveArrayCritical(pixel_array, pixels, 0);
    }
    env->ReleasePrimitiveArrayCritical(paint_array, paint, JNI_ABORT);
    return pixels != nullptr ? JNI_TRUE : JNI_FALSE;
}

namespace {
float combine_coverage(float base, float blend, int mode) {
    constexpr float epsilon = 1.0f / 65535.0f;
    float value;
    switch (mode) {
        case 0: value = blend + base * (1.0f - blend); break;
        case 1: value = base * blend; break;
        case 2: value = std::min(1.0f, base + blend); break;
        case 3: value = std::max(0.0f, base - blend); break;
        case 4: value = std::min(base, blend); break;
        case 5: value = std::max(base, blend); break;
        case 6: value = 1.0f - (1.0f - base) * (1.0f - blend); break;
        case 7: value = base <= 0.5f ? 2.0f * base * blend :
            1.0f - 2.0f * (1.0f - base) * (1.0f - blend); break;
        case 8: value = blend >= 1.0f - epsilon ? (base <= epsilon ? 0.0f : 1.0f) :
            std::min(1.0f, base / (1.0f - blend)); break;
        case 9: value = base >= 1.0f - epsilon ? 1.0f : (blend <= epsilon ? 0.0f :
            1.0f - std::min(1.0f, (1.0f - base) / blend)); break;
        case 10: value = std::max(0.0f, base + blend - 1.0f); break;
        case 11: value = base + blend >= 1.0f ? 1.0f : 0.0f; break;
        default: value = base * (1.0f - blend); break;
    }
    return std::clamp(value, 0.0f, 1.0f);
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_inkloom_engine_v5_tools_NativeRasterOps_nativeCompositeDualCoverage(
    JNIEnv* env, jobject, jintArray destination_array, jshortArray primary_array,
    jshortArray secondary_array, jint stride, jint left, jint top, jint right, jint bottom,
    jint mode, jint color, jboolean erase) {
    const auto required = static_cast<std::int64_t>(stride) * stride;
    if (destination_array == nullptr || stride <= 0 || left < 0 || top < 0 ||
        right <= left || bottom <= top || right > stride || bottom > stride || mode < 0 || mode > 12 ||
        required > env->GetArrayLength(destination_array) ||
        (primary_array != nullptr && required > env->GetArrayLength(primary_array)) ||
        (secondary_array != nullptr && required > env->GetArrayLength(secondary_array))) return JNI_FALSE;
    jshort* primary = primary_array == nullptr ? nullptr : static_cast<jshort*>(env->GetPrimitiveArrayCritical(primary_array, nullptr));
    if (primary_array != nullptr && primary == nullptr) return JNI_FALSE;
    jshort* secondary = secondary_array == nullptr ? nullptr : static_cast<jshort*>(env->GetPrimitiveArrayCritical(secondary_array, nullptr));
    if (secondary_array != nullptr && secondary == nullptr) {
        if (primary != nullptr) env->ReleasePrimitiveArrayCritical(primary_array, primary, JNI_ABORT);
        return JNI_FALSE;
    }
    jint* destination = static_cast<jint*>(env->GetPrimitiveArrayCritical(destination_array, nullptr));
    if (destination == nullptr) {
        if (secondary != nullptr) env->ReleasePrimitiveArrayCritical(secondary_array, secondary, JNI_ABORT);
        if (primary != nullptr) env->ReleasePrimitiveArrayCritical(primary_array, primary, JNI_ABORT);
        return JNI_FALSE;
    }
    const auto rgb = static_cast<std::uint32_t>(color);
    for (int y = top; y < bottom; ++y) for (int x = left; x < right; ++x) {
        const int index = y * stride + x;
        const float coverage = combine_coverage(primary == nullptr ? 0.0f : laid(primary[index]),
            secondary == nullptr ? 0.0f : laid(secondary[index]), mode);
        const auto alpha = static_cast<std::uint32_t>((erase ? 255 : (rgb >> 24)) * coverage + 0.5f);
        destination[index] = static_cast<jint>(erase ? alpha * 0x01010101u : premultiplied(rgb, alpha));
    }
    env->ReleasePrimitiveArrayCritical(destination_array, destination, 0);
    if (secondary != nullptr) env->ReleasePrimitiveArrayCritical(secondary_array, secondary, JNI_ABORT);
    if (primary != nullptr) env->ReleasePrimitiveArrayCritical(primary_array, primary, JNI_ABORT);
    return JNI_TRUE;
}
