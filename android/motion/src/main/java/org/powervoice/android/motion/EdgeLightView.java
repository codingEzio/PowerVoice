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
import android.graphics.PathMeasure;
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
    private static final float INITIAL_SPREAD = 0.075f;
    private static final float FULL_WRAP_SPREAD = 0.525f;

    // Crisp immediate ignition on power side, slow sculpted wrap, calm dwell, gentle dissolve.
    private static final float IGNITION_END = 0.045f;
    private static final float SPREAD_END = 0.61f;
    private static final float FADE_START = 0.69f;

    private static final float EDGE_INSET_DP = 3.8f;
    private static final float FALLBACK_CORNER_DP = 28f;
    private static final float GLOW_CLIP_MARGIN_DP = 72f;

    private static final String EDGE_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float uDensity;\n"
            + "uniform float uInset;\n"
            + "uniform float uRadius;\n"
            + "uniform float uAnchorY;\n"
            + "uniform float uSpread;\n"
            + "uniform float uPhase;\n"
            + "uniform float uGlowAlpha;\n"
            + "uniform float uCoreAlpha;\n"
            + "uniform float uFlare;\n"
            + "uniform float uFadeExpand;\n"
            + "uniform float uTipStrength;\n"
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
            + "    if (dIn >= 56.0 || dOut >= 9.0) {\n"
            + "        return half4(0.0);\n"
            + "    }\n"
            + "    float radialFade = smoothstep(56.0, 14.0, dIn) * smoothstep(9.0, 1.8, dOut);\n"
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
            + "    float distFromAnchor = min(s, 1.0 - s);\n"
            + "\n"
            + "    float tipSoft = 0.058;\n"
            + "    float mask = 1.0 - smoothstep(uSpread - tipSoft, uSpread + 0.012, distFromAnchor);\n"
            + "    if (mask <= 0.001) {\n"
            + "        return half4(0.0);\n"
            + "    }\n"
            + "\n"
            + "    float tipDist = (distFromAnchor - (uSpread - 0.024)) / 0.038;\n"
            + "    float tipCrest = exp(-tipDist * tipDist * 2.2) * uTipStrength;\n"
            + "    float anchorRatio = distFromAnchor / 0.075;\n"
            + "    float anchorProx = exp(-(anchorRatio * anchorRatio));\n"
            + "    float ignitionGlow = anchorProx * uFlare;\n"
            + "\n"
            + "    float theta = s * TWO_PI;\n"
            + "    float w1 = sin(theta * 2.0 - uPhase * 3.2);\n"
            + "    float w2 = sin(theta * 3.0 + uPhase * 2.4 + 1.15);\n"
            + "    float w3 = cos(theta * 5.0 - uPhase * 4.5 + 2.2);\n"
            + "    float swell = 0.5 + 0.5 * (0.48 * w1 + 0.34 * w2 + 0.18 * w3);\n"
            + "    float causticSin = 0.5 + 0.5 * sin(theta * 4.0 - uPhase * 5.2 + dIn * 0.11);\n"
            + "    float caustic = causticSin * causticSin;\n"
            + "\n"
            + "    float dAbs = abs(sdf) / uDensity;\n"
            + "    float dCushion = dIn * 0.92 + dOut * 1.55;\n"
            + "    float cushion = exp(-(dCushion * dCushion) / (18.0 + 6.0 * swell)) * 0.58 * mask * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float dAurora = dIn * 0.85 + dOut * 2.9;\n"
            + "    float auroraWidth = 10.5 + 15.0 * swell + 6.5 * uFadeExpand + 11.0 * ignitionGlow;\n"
            + "    float aurora = exp(-dAurora / auroraWidth) * (0.36 + 0.34 * swell + 0.16 * caustic + 0.30 * ignitionGlow) * mask * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float dBand = dIn * 0.92 + dOut * 1.75;\n"
            + "    float bandWidth = 3.6 + 3.4 * swell + 1.8 * tipCrest + 2.4 * ignitionGlow;\n"
            + "    float bandRatio = dBand / bandWidth;\n"
            + "    float band = exp(-(bandRatio * sqrt(bandRatio))) * (0.88 + 0.24 * swell + 0.28 * tipCrest) * mask * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float spineRatio = (dIn - (2.8 + 4.4 * swell)) / (2.0 + 1.2 * caustic);\n"
            + "    float ribbonSpine = exp(-(spineRatio * spineRatio)) * 0.44 * caustic * mask * radialFade * uGlowAlpha;\n"
            + "\n"
            + "    float coreWidth = 1.45 + 0.45 * tipCrest + 0.80 * ignitionGlow;\n"
            + "    float coreRatio = dAbs / coreWidth;\n"
            + "    float core = exp(-(coreRatio * coreRatio)) * (0.94 + 0.28 * tipCrest + 0.44 * ignitionGlow) * mask * radialFade * uCoreAlpha;\n"
            + "\n"
            + "    float cycle = s * 2.0 - uPhase * 0.24 + dIn * 0.0035;\n"
            + "    float fracCycle = cycle - floor(cycle);\n"
            + "    float tri = 1.0 - abs(2.0 * fracCycle - 1.0);\n"
            + "    half3 spectral;\n"
            + "    if (tri < 0.34) {\n"
            + "        spectral = mix(uHarmonicB.rgb, uGlow.rgb, half(smoothstep(0.0, 0.34, tri)));\n"
            + "    } else if (tri < 0.72) {\n"
            + "        spectral = mix(uGlow.rgb, uHarmonicA.rgb, half(smoothstep(0.34, 0.72, tri)));\n"
            + "    } else {\n"
            + "        spectral = mix(uHarmonicA.rgb, uHarmonicC.rgb, half(smoothstep(0.72, 1.0, tri)));\n"
            + "    }\n"
            + "    spectral = mix(spectral, uHarmonicC.rgb, half(caustic * 0.24));\n"
            + "    half3 ribbonColor = mix(spectral, uRim.rgb, half(clamp(ribbonSpine * 0.45 + tipCrest * 0.35 + ignitionGlow * 0.28, 0.0, 0.70)));\n"
            + "\n"
            + "    float a0 = clamp(cushion, 0.0, 1.0);\n"
            + "    half3 pm = uOutline.rgb * half(a0);\n"
            + "    float alpha = a0;\n"
            + "\n"
            + "    float aLight = clamp(aurora * 0.74 + band * 0.94 + ribbonSpine, 0.0, 1.0);\n"
            + "    pm = ribbonColor * half(aLight) + pm * half(1.0 - aLight);\n"
            + "    alpha = aLight + alpha * (1.0 - aLight);\n"
            + "\n"
            + "    float aCore = clamp(core, 0.0, 1.0);\n"
            + "    half3 hotCore = mix(uRim.rgb, half3(1.0), half(0.38 + 0.36 * ignitionGlow + 0.24 * tipCrest));\n"
            + "    pm = hotCore * half(aCore) + pm * half(1.0 - aCore);\n"
            + "    alpha = aCore + alpha * (1.0 - aCore);\n"
            + "\n"
            + "    alpha = clamp(alpha, 0.0, 1.0);\n"
            + "    pm = min(pm, half3(alpha));\n"
            + "    return half4(pm, half(alpha));\n"
            + "}\n";

    private final Path perimeter = new Path();
    private final Path revealed = new Path();
    private final PathMeasure measure = new PathMeasure();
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
    private float length;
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
        harmonicA = shiftHarmony(glow, 56f, 0.86f, 1.06f, 195f);
        harmonicB = shiftHarmony(glow, -42f, 0.84f, 1.10f, 250f);
        harmonicC = shiftHarmony(glow, 112f, 0.80f, 1.08f, 310f);

        edgeInset = EDGE_INSET_DP * density;
        cornerRadius = FALLBACK_CORNER_DP * density;
        clipMargin = GLOW_CLIP_MARGIN_DP * density;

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
                clipMargin = Math.max(GLOW_CLIP_MARGIN_DP * density, cornerRadius * 0.45f + 60f * density);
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
            progress = 0.16f;
            invalidate();
            postDelayed(finishStatic, STATIC_DURATION_MS);
            return;
        }
        staticMode = false;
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
            setRequestedFrameRate(preferredFrameRate(getDisplay()));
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
        clipMargin = Math.max(GLOW_CLIP_MARGIN_DP * density, cornerRadius * 0.45f + 60f * density);
        anchorY = height * POWER_SIDE_POSITION;
        rebuildPerimeterPath(width, height);
        buildFallbackShaders(width, height);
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
        measure.setPath(perimeter, false);
        length = measure.getLength();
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
        float spreadU = staticMode ? 0.34f : clamp01(p / SPREAD_END);
        // Smooth blended ease keeps the perimeter expansion unhurried and graceful.
        float spreadEase = 0.30f * smooth(spreadU) + 0.70f * (1f - (float) Math.pow(1f - spreadU, 1.65));
        float spreadDist = INITIAL_SPREAD + (FULL_WRAP_SPREAD - INITIAL_SPREAD) * spreadEase;

        float ignitionAlpha = staticMode
                ? 1f
                : 0.70f + 0.30f * easeOutCubic(clamp01(p / IGNITION_END));

        float fadeU = staticMode ? 0f : clamp01((p - FADE_START) / (1f - FADE_START));
        float fadeSmooth = smooth(fadeU);
        float fade = (1f - fadeSmooth) * (1f - 0.18f * fadeU);

        float glowAlpha = ignitionAlpha * fade;
        float coreAlpha = ignitionAlpha * (float) Math.pow(Math.max(0f, fade), 1.25);

        float flareIn = staticMode ? 1f : 0.68f + 0.32f * easeOutCubic(clamp01(p / 0.040f));
        float flareOut = staticMode ? 0.75f : 1f - smooth(clamp01((p - 0.12f) / 0.32f));
        float flare = flareIn * flareOut * fade;
        float tipStrength = staticMode ? 0f : 1f - smooth(clamp01((spreadU - 0.76f) / 0.24f));
        float phase = staticMode ? 0.35f : p * (float) (2.0 * Math.PI);

        if (agslShader != null && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated()) {
            drawAgsl(canvas, width, height, spreadDist, phase, glowAlpha, coreAlpha,
                    flare, fadeSmooth, tipStrength);
            return;
        }
        drawFallback(canvas, width, height, spreadDist, glowAlpha, coreAlpha, flare, phase);
    }

    private void drawAgsl(Canvas canvas, int width, int height, float spreadDist, float phase,
            float glowAlpha, float coreAlpha, float flare, float fadeExpand, float tipStrength) {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        agslShader.setFloatUniform("uSize", (float) width, (float) height);
        agslShader.setFloatUniform("uDensity", density);
        agslShader.setFloatUniform("uInset", edgeInset);
        agslShader.setFloatUniform("uRadius", cornerRadius);
        agslShader.setFloatUniform("uAnchorY", anchorY);
        agslShader.setFloatUniform("uSpread", spreadDist);
        agslShader.setFloatUniform("uPhase", phase);
        agslShader.setFloatUniform("uGlowAlpha", glowAlpha);
        agslShader.setFloatUniform("uCoreAlpha", coreAlpha);
        agslShader.setFloatUniform("uFlare", flare);
        agslShader.setFloatUniform("uFadeExpand", fadeExpand);
        agslShader.setFloatUniform("uTipStrength", tipStrength);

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

    private void drawFallback(Canvas canvas, int width, int height, float spreadDist,
            float glowAlpha, float coreAlpha, float flare, float phase) {
        if (length <= 0f) {
            return;
        }
        float distance = Math.min(length * 0.5f, length * spreadDist);
        revealed.rewind();
        measure.getSegment(0f, distance, revealed, true);
        measure.getSegment(length - distance, length, revealed, true);

        if (fallbackSweep != null) {
            sweepMatrix.setRotate((float) Math.toDegrees(phase), width * 0.52f, anchorY);
            fallbackSweep.setLocalMatrix(sweepMatrix);
        }

        fallbackPaint.setShader(null);
        stroke(canvas, outline, 13f, glowAlpha * 0.45f);

        fallbackPaint.setShader(fallbackSweep);
        stroke(canvas, Color.WHITE, 34f, glowAlpha * 0.20f);
        stroke(canvas, Color.WHITE, 20f, glowAlpha * 0.36f);
        stroke(canvas, Color.WHITE, 9f, glowAlpha * 0.85f);

        fallbackPaint.setShader(null);
        stroke(canvas, rim, 3.2f, coreAlpha);

        if (flare > 0.01f && fallbackFlare != null) {
            flarePaint.setAlpha(Math.round(255 * flare * 0.78f));
            canvas.drawCircle(width - edgeInset, anchorY, 110f * density, flarePaint);
        }
    }

    private void stroke(Canvas canvas, int color, float width, float intensity) {
        fallbackPaint.setColor(color);
        fallbackPaint.setAlpha(Math.round(255 * clamp01(intensity)));
        fallbackPaint.setStrokeWidth(width * density);
        canvas.drawPath(revealed, fallbackPaint);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static float smooth(float value) {
        float t = clamp01(value);
        return t * t * (3f - 2f * t);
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
