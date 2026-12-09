// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.motion;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;

/** Shared renderer for one edge light in the app or in the system overlay. */
public final class EdgeLightView extends View {
    public record Colors(int rim, int glow, int outline) {}

    public static final float DEFAULT_OPACITY = 0.78f;
    private static final long STATIC_DURATION_MS = 260;
    private static final float POWER_SIDE_POSITION = 0.43f;

    // Sharp frame-1 full-perimeter recognition, continuous orbital & bilateral glide, clean finish.
    private static final float IGNITION_END = 0.032f;
    private static final float SNAP_END = 0.068f;
    private static final float SWEEP_END = 0.88f;
    private static final float FADE_START = 0.66f;

    private static final float EDGE_INSET_DP = 3.4f;
    private static final float FALLBACK_CORNER_DP = 28f;
    private static final float MAX_INWARD_DP = 42f;

    private static final String EDGE_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float uDensity;\n"
            + "uniform float uInset;\n"
            + "uniform float uRadius;\n"
            + "uniform float uAnchorY;\n"
            + "uniform float uWavePos;\n"
            + "uniform float uWaveStrength;\n"
            + "uniform float uOrbit;\n"
            + "uniform float uChromaMix;\n"
            + "uniform float uGlowAlpha;\n"
            + "uniform float uCoreAlpha;\n"
            + "uniform float uSnap;\n"
            + "uniform float uFlare;\n"
            + "uniform float uRetract;\n"
            + "layout(color) uniform half4 uRim;\n"
            + "layout(color) uniform half4 uGlow;\n"
            + "layout(color) uniform half4 uOutline;\n"
            + "layout(color) uniform half4 uHarmonicA;\n"
            + "layout(color) uniform half4 uHarmonicB;\n"
            + "layout(color) uniform half4 uHarmonicC;\n"
            + "\n"
            + "half4 main(float2 fragCoord) {\n"
            + "    const float PI = 3.14159265;\n"
            + "    const float TWO_PI = 6.28318530;\n"
            + "    float2 center = uSize * 0.5;\n"
            + "    float2 rectHalf = max(float2(2.0), center - uInset);\n"
            + "    float radius = clamp(uRadius, 1.0, min(rectHalf.x, rectHalf.y) - 0.5);\n"
            + "    float2 p = fragCoord - center;\n"
            + "    float2 inner = max(float2(0.0), rectHalf - radius);\n"
            + "    float2 q = abs(p) - inner;\n"
            + "    float sdf = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;\n"
            + "\n"
            + "    float dIn = max(0.0, -sdf) / uDensity;\n"
            + "    float dOut = max(0.0, sdf) / uDensity;\n"
            + "    if (dIn >= 42.0 || dOut >= 7.0) {\n"
            + "        return half4(0.0);\n"
            + "    }\n"
            + "    float radialFade = smoothstep(42.0, 9.0, dIn) * smoothstep(7.0, 1.1, dOut);\n"
            + "\n"
            + "    float bx = inner.x;\n"
            + "    float by = inner.y;\n"
            + "    float arcQ = 0.5 * PI * radius;\n"
            + "    float perim = max(1.0, 4.0 * bx + 4.0 * by + 4.0 * arcQ);\n"
            + "    float lenCW = 0.0;\n"
            + "    if (p.x > bx && p.y > by) {\n"
            + "        lenCW = by + atan(p.y - by, p.x - bx) * radius;\n"
            + "    } else if (p.x < -bx && p.y > by) {\n"
            + "        lenCW = by + arcQ + 2.0 * bx + atan(-p.x - bx, p.y - by) * radius;\n"
            + "    } else if (p.x < -bx && p.y < -by) {\n"
            + "        lenCW = 3.0 * by + 2.0 * arcQ + 2.0 * bx + atan(-p.y - by, -p.x - bx) * radius;\n"
            + "    } else if (p.x > bx && p.y < -by) {\n"
            + "        lenCW = 3.0 * by + 3.0 * arcQ + 4.0 * bx + atan(p.x - bx, -p.y - by) * radius;\n"
            + "    } else {\n"
            + "        float dx = abs(p.x) - bx;\n"
            + "        float dy = abs(p.y) - by;\n"
            + "        if (dx >= dy) {\n"
            + "            if (p.x >= 0.0) {\n"
            + "                lenCW = p.y >= 0.0 ? p.y : perim + p.y;\n"
            + "            } else {\n"
            + "                lenCW = by + 2.0 * arcQ + 2.0 * bx + (by - p.y);\n"
            + "            }\n"
            + "        } else {\n"
            + "            if (p.y >= 0.0) {\n"
            + "                lenCW = by + arcQ + (bx - p.x);\n"
            + "            } else {\n"
            + "                lenCW = 3.0 * by + 3.0 * arcQ + 2.0 * bx + (p.x + bx);\n"
            + "            }\n"
            + "        }\n"
            + "    }\n"
            + "\n"
            + "    float anchorLen = clamp(uAnchorY - center.y, -by, by);\n"
            + "    float rel = lenCW - anchorLen;\n"
            + "    rel = rel - perim * floor(rel / perim);\n"
            + "    float s = rel / perim;\n"
            + "    float theta = s * TWO_PI;\n"
            + "    float symPos = 0.5 - 0.5 * cos(theta);\n"
            + "\n"
            + "    float waveDelta = (symPos - uWavePos) / 0.46;\n"
            + "    float waveCrest = exp(-(waveDelta * waveDelta)) * uWaveStrength;\n"
            + "    float ignitionGlow = exp(-(symPos / 0.062)) * uFlare;\n"
            + "\n"
            + "    float breath = 0.5 + 0.5 * cos(theta * 2.0 - uOrbit * 3.85);\n"
            + "    float energy = clamp(0.28 * breath + 0.72 * waveCrest + 0.34 * ignitionGlow + 0.16 * uSnap, 0.0, 1.22);\n"
            + "\n"
            + "    float dAbs = abs(sdf) / uDensity;\n"
            + "    float dCushion = dIn * 0.72 + dOut * 1.14;\n"
            + "    float cushion = exp(-(dCushion * dCushion) / (30.0 + 13.0 * energy - 7.0 * uRetract))\n"
            + "            * (0.82 + 0.10 * waveCrest) * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float dAurora = dIn * 0.88 + dOut * 2.6;\n"
            + "    float auroraWidth = max(4.2, 9.4 + 10.2 * energy - 4.0 * uRetract);\n"
            + "    float aurora = exp(-dAurora / auroraWidth) * (0.36 + 0.34 * energy) * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float dBand = dIn * 0.92 + dOut * 1.72;\n"
            + "    float bandWidth = max(2.2, 3.8 + 2.2 * energy - 1.1 * uRetract);\n"
            + "    float bandRatio = dBand / bandWidth;\n"
            + "    float band = exp(-(bandRatio * bandRatio)) * (0.86 + 0.20 * waveCrest + 0.14 * breath) * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float spineCenter = (2.1 + 2.2 * waveCrest) * (1.0 - 0.35 * uRetract);\n"
            + "    float spineRatio = (dIn - spineCenter) / (1.85 + 0.85 * breath);\n"
            + "    float ribbonSpine = exp(-(spineRatio * spineRatio)) * (0.28 + 0.38 * waveCrest) * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float coreWidth = 1.24 + 0.44 * waveCrest + 0.42 * ignitionGlow + 0.28 * uSnap - 0.24 * uRetract;\n"
            + "    float coreRatio = dAbs / max(0.75, coreWidth);\n"
            + "    float core = exp(-(coreRatio * coreRatio))\n"
            + "            * (0.92 + 0.22 * waveCrest + 0.26 * ignitionGlow + 0.18 * uSnap) * radialFade * uCoreAlpha;\n"
            + "\n"
            + "    float travelAngle = theta - uOrbit * 3.70 + dIn * 0.020 + waveCrest * 0.40;\n"
            + "    float c1 = 0.5 + 0.5 * cos(travelAngle);\n"
            + "    float c2 = 0.5 + 0.5 * sin(travelAngle);\n"
            + "    half3 pairA = mix(uHarmonicB.rgb, uGlow.rgb, half(c1));\n"
            + "    half3 pairB = mix(uHarmonicA.rgb, uHarmonicC.rgb, half(c1));\n"
            + "    half3 harmonicColor = mix(pairA, pairB, half(c2));\n"
            + "    half3 spectral = mix(uGlow.rgb, harmonicColor, half(uChromaMix));\n"
            + "    float rimBlend = clamp(0.16 + 0.38 * waveCrest + 0.24 * ribbonSpine + 0.22 * ignitionGlow + 0.20 * uSnap, 0.0, 0.76);\n"
            + "    half3 ribbonColor = mix(spectral, uRim.rgb, half(rimBlend));\n"
            + "\n"
            + "    float a0 = clamp(cushion, 0.0, 1.0);\n"
            + "    half3 pm = uOutline.rgb * half(a0);\n"
            + "    float alpha = a0;\n"
            + "\n"
            + "    float aLight = clamp(aurora * 0.74 + band * 0.86 + ribbonSpine * 0.88, 0.0, 0.92);\n"
            + "    pm = ribbonColor * half(aLight) + pm * half(1.0 - aLight);\n"
            + "    alpha = aLight + alpha * (1.0 - aLight);\n"
            + "\n"
            + "    float aCore = clamp(core, 0.0, 1.0);\n"
            + "    half3 hotCore = mix(uRim.rgb, half3(1.0), half(clamp(0.14 + 0.26 * waveCrest + 0.20 * ignitionGlow + 0.22 * uSnap, 0.0, 0.68)));\n"
            + "    pm = hotCore * half(aCore) + pm * half(1.0 - aCore);\n"
            + "    alpha = aCore + alpha * (1.0 - aCore);\n"
            + "\n"
            + "    alpha = clamp(alpha, 0.0, 1.0);\n"
            + "    pm = min(pm, half3(alpha));\n"
            + "    return half4(pm, half(alpha));\n"
            + "}\n";

    private final Path perimeter = new Path();
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flarePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix sweepMatrix = new Matrix();
    private final Runnable finishStatic = this::finish;
    private final float density;
    private final int rim;
    private final int glow;
    private final int outline;
    private final int harmonicA;
    private final int harmonicB;
    private final int harmonicC;
    private final RuntimeShader agslShader;

    private SweepGradient fallbackSweep;
    private RadialGradient fallbackFlare;
    private ValueAnimator motion;
    private Runnable finished;
    private boolean started;
    private boolean staticMode;
    private float progress;
    private float edgeInset;
    private float cornerRadius;
    private float anchorY;
    private float clipMargin;

    public EdgeLightView(Context context, Colors colors) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        rim = opaque(colors.rim());
        glow = opaque(colors.glow());
        outline = opaque(colors.outline());

        int[] harmonics = deriveHarmonics(glow);
        harmonicA = harmonics[0];
        harmonicB = harmonics[1];
        harmonicC = harmonics[2];

        edgeInset = EDGE_INSET_DP * density;
        cornerRadius = FALLBACK_CORNER_DP * density;
        clipMargin = computeClipMargin();

        fallbackPaint.setStyle(Paint.Style.STROKE);
        fallbackPaint.setStrokeCap(Paint.Cap.ROUND);
        fallbackPaint.setStrokeJoin(Paint.Join.ROUND);

        agslShader = createAgslShader();
        if (agslShader != null) {
            shaderPaint.setShader(agslShader);
        }
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private RuntimeShader createAgslShader() {
        if (Build.VERSION.SDK_INT < 33) {
            return null;
        }
        try {
            RuntimeShader shader = new RuntimeShader(EDGE_AGSL);
            shader.setColorUniform("uRim", rim);
            shader.setColorUniform("uGlow", glow);
            shader.setColorUniform("uOutline", outline);
            shader.setColorUniform("uHarmonicA", harmonicA);
            shader.setColorUniform("uHarmonicB", harmonicB);
            shader.setColorUniform("uHarmonicC", harmonicC);
            return shader;
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** A host mounts a fresh view for one pulse. Completion runs once, including on detach. */
    public void play(Runnable completion) {
        if (started) {
            stopMotion();
            finish();
            started = false;
        }
        finished = completion;
        if (isAttachedToWindow()) {
            startPulse();
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateRoundedCorners(getRootWindowInsets());
        if (finished != null && !started) {
            startPulse();
        } else if (started && !staticMode) {
            requestDisplayFrameRate();
        }
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        updateRoundedCorners(insets);
        return super.onApplyWindowInsets(insets);
    }

    private void updateRoundedCorners(WindowInsets insets) {
        if (Build.VERSION.SDK_INT < 31 || insets == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        float rawRadius = maxCornerRadius(insets);
        if (rawRadius > 0f) {
            float shortestSide = Math.min(getWidth(), getHeight());
            float inset = Math.min(edgeInset, shortestSide / 8f);
            float resolved = Math.max(12f * density, rawRadius - inset);
            if (Math.abs(resolved - cornerRadius) > 0.5f) {
                cornerRadius = resolved;
                clipMargin = computeClipMargin();
                rebuildPerimeterPath(getWidth(), getHeight());
                invalidate();
            }
        }
    }

    private static float maxCornerRadius(WindowInsets insets) {
        if (Build.VERSION.SDK_INT < 31) {
            return 0f;
        }
        int max = 0;
        int[] positions = {
                RoundedCorner.POSITION_TOP_LEFT,
                RoundedCorner.POSITION_TOP_RIGHT,
                RoundedCorner.POSITION_BOTTOM_RIGHT,
                RoundedCorner.POSITION_BOTTOM_LEFT
        };
        for (int position : positions) {
            RoundedCorner corner = insets.getRoundedCorner(position);
            if (corner != null) {
                max = Math.max(max, corner.getRadius());
            }
        }
        return max;
    }

    private void startPulse() {
        started = true;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            staticMode = true;
            progress = 0.22f;
            invalidate();
            postDelayed(finishStatic, STATIC_DURATION_MS);
            return;
        }
        staticMode = false;
        progress = 0f;
        requestDisplayFrameRate();
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(getResources().getInteger(R.integer.edge_light_duration_ms));
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(animation -> {
            progress = (float) animation.getAnimatedValue();
            invalidate();
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animator) {
                motion = null;
                finish();
            }
        });
        motion.start();
    }

    private void requestDisplayFrameRate() {
        if (Build.VERSION.SDK_INT >= 35) {
            float rate = preferredFrameRate(getDisplay());
            if (rate > 0f) {
                setRequestedFrameRate(rate);
            }
        }
    }

    // Limit the hint to refresh rates supported at the existing resolution.
    public static float preferredFrameRate(Display display) {
        if (display == null) {
            return 0f;
        }
        Display.Mode active = display.getMode();
        float peak = active.getRefreshRate();
        for (Display.Mode mode : display.getSupportedModes()) {
            if (mode.getPhysicalWidth() == active.getPhysicalWidth()
                    && mode.getPhysicalHeight() == active.getPhysicalHeight()) {
                peak = Math.max(peak, mode.getRefreshRate());
            }
        }
        return peak;
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();
        super.onDetachedFromWindow();
        if (finished != null) {
            new Handler(Looper.getMainLooper()).post(this::finish);
        }
    }

    public void cancel() {
        stopMotion();
        finish();
    }

    private void stopMotion() {
        removeCallbacks(finishStatic);
        if (motion != null) {
            motion.removeAllListeners();
            motion.removeAllUpdateListeners();
            motion.cancel();
            motion = null;
        }
    }

    private void finish() {
        Runnable completion = finished;
        finished = null;
        if (completion != null) {
            completion.run();
        }
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        float shortestSide = Math.min(width, height);
        edgeInset = Math.min(EDGE_INSET_DP * density, shortestSide / 8f);
        float fallback = Math.min(FALLBACK_CORNER_DP * density, shortestSide / 4f);
        if (Build.VERSION.SDK_INT >= 31 && getRootWindowInsets() != null) {
            float raw = maxCornerRadius(getRootWindowInsets());
            cornerRadius = raw > 0f ? Math.max(12f * density, raw - edgeInset) : fallback;
        } else {
            cornerRadius = fallback;
        }
        clipMargin = computeClipMargin();
        anchorY = height * POWER_SIDE_POSITION;
        rebuildPerimeterPath(width, height);
        buildFallbackShaders(width, height);
    }

    private float computeClipMargin() {
        float maxInwardPx = MAX_INWARD_DP * density;
        return edgeInset + Math.max(maxInwardPx, 0.293f * cornerRadius + 0.707f * maxInwardPx);
    }

    private void rebuildPerimeterPath(int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        float left = edgeInset;
        float top = edgeInset;
        float right = width - edgeInset;
        float bottom = height - edgeInset;
        float radius = Math.min(cornerRadius, Math.min(right - left, bottom - top) * 0.48f);
        float anchor = Math.max(top + radius, Math.min(bottom - radius, anchorY));

        perimeter.rewind();
        perimeter.moveTo(right, anchor);
        perimeter.lineTo(right, top + radius);
        perimeter.quadTo(right, top, right - radius, top);
        perimeter.lineTo(left + radius, top);
        perimeter.quadTo(left, top, left, top + radius);
        perimeter.lineTo(left, bottom - radius);
        perimeter.quadTo(left, bottom, left + radius, bottom);
        perimeter.lineTo(right - radius, bottom);
        perimeter.quadTo(right, bottom, right, bottom - radius);
        perimeter.lineTo(right, anchor);
    }

    private void buildFallbackShaders(int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int[] ringColors = {glow, harmonicA, harmonicC, rim, harmonicB, glow};
        fallbackSweep = new SweepGradient(width * 0.52f, anchorY, ringColors, null);
        fallbackFlare = new RadialGradient(
                width - edgeInset, anchorY, Math.max(1f, 110f * density),
                new int[]{withAlpha(rim, 230), withAlpha(glow, 135), 0x00000000},
                new float[]{0f, 0.36f, 1f},
                Shader.TileMode.CLAMP);
        flarePaint.setShader(fallbackFlare);
    }

    @Override protected void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        float p = clamp01(progress);
        float sweepU = staticMode ? 0.40f : clamp01(p / SWEEP_END);
        float wavePos = -0.06f + 1.28f * cosineEase(sweepU);
        float waveStrength = staticMode
                ? 0.68f
                : (0.88f + 0.12f * easeOutCubic(clamp01(p / IGNITION_END)))
                        * (1f - 0.46f * cosineEase(clamp01((p - 0.60f) / 0.38f)));

        // First visible frame lights all sides and corners sharply at 92% and locks to 100%.
        float ignitionAlpha = staticMode
                ? 1f
                : 0.92f + 0.08f * easeOutCubic(clamp01(p / IGNITION_END));
        float snap = staticMode ? 0.25f : 1f - easeOutCubic(clamp01(p / SNAP_END));

        float fadeU = staticMode ? 0f : clamp01((p - FADE_START) / (1f - FADE_START));
        float retract = quinticEase(fadeU);
        float fade = 1f - retract;

        float glowAlpha = ignitionAlpha * fade;
        float coreAlpha = ignitionAlpha * fade * (1f - 0.18f * retract);

        float flareIn = staticMode ? 1f : 0.90f + 0.10f * easeOutCubic(clamp01(p / IGNITION_END));
        float flareOut = staticMode ? 0.45f : 1f - cosineEase(clamp01((p - 0.04f) / 0.28f));
        float flare = flareIn * flareOut * fade;

        // Continuous monotonic orbital glide from first frame through the final dissolve.
        float orbit = staticMode ? 0.30f : (p - 0.24f * p * p) / 0.76f;
        float chromaMix = staticMode
                ? 0.82f
                : 0.58f + 0.42f * (float) Math.sin(Math.PI * clamp01(p / 0.86f));

        if (agslShader != null && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated()) {
            drawAgsl(canvas, width, height, wavePos, waveStrength, orbit, chromaMix,
                    glowAlpha, coreAlpha, snap, flare, retract);
            return;
        }
        drawFallback(canvas, width, height, glowAlpha, coreAlpha, flare, orbit);
    }

    private void drawAgsl(Canvas canvas, int width, int height, float wavePos, float waveStrength,
            float orbit, float chromaMix, float glowAlpha, float coreAlpha, float snap,
            float flare, float retract) {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        agslShader.setFloatUniform("uSize", (float) width, (float) height);
        agslShader.setFloatUniform("uDensity", density);
        agslShader.setFloatUniform("uInset", edgeInset);
        agslShader.setFloatUniform("uRadius", cornerRadius);
        agslShader.setFloatUniform("uAnchorY", anchorY);
        agslShader.setFloatUniform("uWavePos", wavePos);
        agslShader.setFloatUniform("uWaveStrength", waveStrength);
        agslShader.setFloatUniform("uOrbit", orbit);
        agslShader.setFloatUniform("uChromaMix", chromaMix);
        agslShader.setFloatUniform("uGlowAlpha", glowAlpha);
        agslShader.setFloatUniform("uCoreAlpha", coreAlpha);
        agslShader.setFloatUniform("uSnap", snap);
        agslShader.setFloatUniform("uFlare", flare);
        agslShader.setFloatUniform("uRetract", retract);

        float innerLeft = clipMargin;
        float innerTop = clipMargin;
        float innerRight = width - clipMargin;
        float innerBottom = height - clipMargin;
        if (innerRight > innerLeft && innerBottom > innerTop) {
            canvas.save();
            canvas.clipOutRect(innerLeft, innerTop, innerRight, innerBottom);
            canvas.drawRect(0f, 0f, width, height, shaderPaint);
            canvas.restore();
        } else {
            canvas.drawRect(0f, 0f, width, height, shaderPaint);
        }
    }

    private void drawFallback(Canvas canvas, int width, int height,
            float glowAlpha, float coreAlpha, float flare, float orbit) {
        if (perimeter.isEmpty()) {
            return;
        }

        if (fallbackSweep != null) {
            sweepMatrix.setRotate(orbit * 212f, width * 0.52f, anchorY);
            fallbackSweep.setLocalMatrix(sweepMatrix);
        }

        fallbackPaint.setShader(null);
        stroke(canvas, outline, 12f, glowAlpha * 0.62f);

        fallbackPaint.setShader(fallbackSweep);
        stroke(canvas, Color.WHITE, 26f, glowAlpha * 0.24f);
        stroke(canvas, Color.WHITE, 15f, glowAlpha * 0.46f);
        stroke(canvas, Color.WHITE, 7.5f, glowAlpha * 0.88f);

        fallbackPaint.setShader(null);
        stroke(canvas, rim, 3.0f, coreAlpha);

        if (flare > 0.01f && fallbackFlare != null) {
            flarePaint.setAlpha(Math.round(255 * flare * 0.80f));
            canvas.drawCircle(width - edgeInset, anchorY, 100f * density, flarePaint);
        }
    }

    private void stroke(Canvas canvas, int color, float width, float intensity) {
        fallbackPaint.setColor(color);
        fallbackPaint.setAlpha(Math.round(255 * clamp01(intensity)));
        fallbackPaint.setStrokeWidth(width * density);
        canvas.drawPath(perimeter, fallbackPaint);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static float cosineEase(float value) {
        return 0.5f - 0.5f * (float) Math.cos(Math.PI * clamp01(value));
    }

    private static float quinticEase(float value) {
        float t = clamp01(value);
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    private static float easeOutCubic(float value) {
        float inv = 1f - clamp01(value);
        return 1f - inv * inv * inv;
    }

    private static int opaque(int color) {
        return Color.alpha(color) == 0 ? (0xFF000000 | color) : color;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    private static int[] deriveHarmonics(int baseColor) {
        float[] hsv = new float[3];
        Color.colorToHSV(baseColor, hsv);
        float hue = hsv[0];
        if (hsv[1] > 0.08f && (hue < 55f || hue > 315f)) {
            // Warm amber/solar sector avoids muddy olive-green crossovers.
            return new int[]{
                    shiftHarmony(baseColor, 24f, 0.84f, 0.94f, 42f),
                    shiftHarmony(baseColor, -26f, 0.86f, 0.92f, 12f),
                    shiftHarmony(baseColor, -52f, 0.82f, 0.90f, 332f)
            };
        }
        return new int[]{
                shiftHarmony(baseColor, 54f, 0.88f, 0.90f, 195f),
                shiftHarmony(baseColor, -40f, 0.86f, 0.92f, 250f),
                shiftHarmony(baseColor, 106f, 0.84f, 0.88f, 310f)
        };
    }

    private static int shiftHarmony(int baseColor, float hueDelta, float minSat, float valueScale, float achromaticHue) {
        float[] hsv = new float[3];
        Color.colorToHSV(baseColor, hsv);
        if (hsv[1] <= 0.08f) {
            hsv[0] = achromaticHue;
            hsv[1] = 0.34f;
            hsv[2] = Math.max(0.82f, hsv[2]);
        } else {
            hsv[0] = (hsv[0] + hueDelta + 360f) % 360f;
            hsv[1] = Math.max(hsv[1], minSat);
            hsv[2] = Math.max(0.65f, Math.min(1f, hsv[2] * valueScale));
        }
        return Color.HSVToColor(hsv);
    }
}
