#pragma once

#include <cmath>

/**
 * Lanczos weights of one axis for a sample [fraction] (0 until 1) past the pixel left of (or
 * above) it: 2 * [lobes] taps written to [out], normalised so a flat colour stays flat. Returns
 * the first tap's offset from that pixel. Matches SelectionInterpolation.axisWeights.
 */
inline int inkloom_lanczos_weights(int lobes, float fraction, float* out) {
    constexpr double pi = 3.14159265358979323846;
    const int first = 1 - lobes;
    float sum = 0;
    for (int i = 0; i < 2 * lobes; ++i) {
        const double x = std::abs(static_cast<double>(static_cast<float>(fraction - static_cast<float>(first + i))));
        double weight;
        if (x < 1e-6) weight = 1;
        else if (x >= lobes) weight = 0;
        else { const double px = pi * x; weight = lobes * std::sin(px) * std::sin(px / lobes) / (px * px); }
        out[i] = static_cast<float>(weight);
        sum += out[i];
    }
    if (sum != 0) for (int i = 0; i < 2 * lobes; ++i) out[i] /= sum;
    return first;
}
