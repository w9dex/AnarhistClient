/********************************************************************************/
/*                                                                              */
/*    Noble Shaders                                                             */
/*    Copyright (C) 2026  Belmu                                                 */
/*                                                                              */
/*    This program is free software: you can redistribute it and/or modify      */
/*    it under the terms of the GNU General Public License as published by      */
/*    the Free Software Foundation, either version 3 of the License, or         */
/*    (at your option) any later version.                                       */
/*                                                                              */
/*    This program is distributed in the hope that it will be useful,           */
/*    but WITHOUT ANY WARRANTY; without even the implied warranty of            */
/*    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the             */
/*    GNU General Public License for more details.                              */
/*                                                                              */
/*    You should have received a copy of the GNU General Public License         */
/*    along with this program.  If not, see <https://www.gnu.org/licenses/>.    */
/*                                                                              */
/********************************************************************************/

#ifndef RUHTLES_NOBLE_OPTICS_GLSL
#define RUHTLES_NOBLE_OPTICS_GLSL

// Ruhtles adaptation, 2026-11-25. Adapted from Noble's utility/phase.glsl and material/fresnel.glsl at 60fed66.
// The GPL license is in assets/ruhtles/licenses/Noble-GPL-3.0.txt.
// Use radiance with the Ruhtles sun direction and air-to-water interface.
float nobleCornetteShanksPhase(float cosTheta, float g) {
    const float normalization = 3.0 / (8.0 * 3.141592654);
    float gg = g * g;
    float numerator = (1.0 - gg) * (1.0 + cosTheta * cosTheta);
    float denominator = (2.0 + gg) * pow(1.0 + gg - 2.0 * g * cosTheta, 1.5);
    return normalization * numerator / denominator;
}

float nobleWaterFresnel(float cosThetaI) {
    // Specialize Noble's unpolarized dielectric Fresnel to air and water.
    const float n = 1.333;
    float sinThetaTSq = (1.0 - cosThetaI * cosThetaI) / (n * n);
    float cosThetaT = sqrt(max(0.0, 1.0 - sinThetaTSq));
    float rs = (cosThetaI - n * cosThetaT) / (cosThetaI + n * cosThetaT);
    float rp = (cosThetaT - n * cosThetaI) / (cosThetaT + n * cosThetaI);
    return clamp((rs * rs + rp * rp) * 0.5, 0.0, 1.0);
}

#endif
