package com.newtube.mobile.ui.common;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.util.function.Consumer;

/**
 * MEETUBE(liquid nav): one capsule of clear glass, solid like a rod: what is behind it stays sharp,
 * upright and stretched along the middle and mirrored toward the edges, under a soft inner glow and
 * a hairline rim. The numbers were measured off a recording of the design (the page scrolling under
 * the bar gives the bend row by row): the bend reaches the middle of the glass, and at the edge
 * looks {@code reach} heights inward.
 */
@RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
final class LiquidRod {
    /** The nav bar itself, and the lit tab's smaller glass lying on it. */
    static final int BAR = 0;
    static final int TAB = 1;

    private static final String AGSL =
            "uniform shader content;\n"
            + "uniform float2 origin;\n"
            + "uniform float2 size;\n"
            + "uniform float amount;\n"
            + "uniform float dispersion;\n"
            + "uniform float4 light;\n" // glow at the top, at the bottom, its depth; the rim's strength
            + "uniform float dp;\n"
            + "uniform float ink;\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = size * 0.5;\n"
            + "    float2 p = coord - origin - halfSize;\n"
            + "    float radius = min(halfSize.x, halfSize.y);\n"
            + "    float2 corner = max(abs(p) - (halfSize - float2(radius)), 0.0);\n"
            + "    float reach = length(corner);\n"
            + "    float sd = reach - radius;\n"
            + "    float cover = clamp(0.5 - sd, 0.0, 1.0);\n"
            + "    if (cover <= 0.0) return half4(0.0);\n"
            + "    float2 normal = sign(p) * corner / max(reach, 0.001);\n"
            // a circle profile (Kyant's lens), bent all the way to the middle
            + "    float u = clamp(1.0 + min(sd, 0.0) / radius, 0.0, 1.0);\n"
            + "    float2 bend = -amount * (1.0 - sqrt(1.0 - u * u)) * normal;\n"
            + "    float2 at = coord + bend;\n"
            + "    float2 split = bend * dispersion * (p.x * p.y) / (halfSize.x * halfSize.y);\n"
            + "    half3 c1 = content.eval(at + split).rgb;\n"
            + "    half3 c2 = content.eval(at + split * 0.5).rgb;\n"
            + "    half3 c3 = content.eval(at).rgb;\n"
            + "    half3 c4 = content.eval(at - split * 0.5).rgb;\n"
            + "    half3 c5 = content.eval(at - split).rgb;\n"
            + "    half3 color = half3((c1.r + c2.r) * 0.5, (c2.g + c3.g + c4.g) / 3.0, (c4.b + c5.b) * 0.5);\n"
            + "    float fall = clamp(1.0 + sd / light.z, 0.0, 1.0);\n"
            + "    float glow = mix(light.x, light.y, clamp((coord.y - origin.y) / size.y, 0.0, 1.0)) * fall * fall;\n"
            + "    float rim = light.w * clamp(1.0 - abs(sd + 0.75 * dp) / dp, 0.0, 1.0);\n"
            + "    color = mix(color, half3(ink), half(clamp(glow + rim, 0.0, 1.0)));\n"
            + "    return half4(color, 1.0) * cover;\n"
            + "}\n";

    private final RenderNode mNode;
    private final RuntimeShader mShader = new RuntimeShader(AGSL);
    private final int mKind;
    private final boolean mLight;
    private final float mDp;
    /** What the effect was built for. */
    private float mW;
    private float mH;
    private float mBlur;
    private float mX;
    private float mY;

    LiquidRod(int kind, boolean light, float density) {
        mNode = new RenderNode(kind == BAR ? "MeeTube liquid bar" : "MeeTube liquid tab");
        mKind = kind;
        mLight = light;
        mDp = density;
    }

    /**
     * Draws the glass at {@code box}, bending what {@code behind} draws (opaque, in the canvas's
     * own coordinates), blurred by {@code blur} px first when over zero.
     */
    void draw(@NonNull Canvas canvas, @NonNull RectF box, float blur, @NonNull Consumer<Canvas> behind) {
        float w = box.width();
        float h = box.height();
        if (w < 1f || h < 1f) {
            return;
        }
        float amount = Math.min(w, h) * (mKind == BAR ? 1f : 1.45f);
        // The tab's edge looks past its far side: the node is that much larger than the glass.
        int margin = (int) Math.ceil(amount - Math.min(w, h)) + 2;
        if (w != mW || h != mH || blur != mBlur) {
            mW = w;
            mH = h;
            mBlur = blur;
            mNode.setPosition(0, 0, (int) Math.ceil(w) + 2 * margin, (int) Math.ceil(h) + 2 * margin);
            mNode.setRenderEffect(effect(w, h, amount, margin, blur));
        }
        mX = box.left - margin;
        mY = box.top - margin;
        Canvas recording = mNode.beginRecording();
        try {
            recording.translate(-mX, -mY);
            behind.accept(recording);
        } finally {
            mNode.endRecording();
        }
        redraw(canvas);
    }

    /** The glass as last drawn, again (seen through another glass on top of it). */
    void redraw(@NonNull Canvas canvas) {
        if (!mNode.hasDisplayList()) {
            return;
        }
        canvas.save();
        canvas.translate(mX, mY);
        canvas.drawRenderNode(mNode);
        canvas.restore();
    }

    void setAlpha(float alpha) {
        mNode.setAlpha(alpha);
    }

    private RenderEffect effect(float w, float h, float amount, int margin, float blur) {
        boolean bar = mKind == BAR;
        // White light in the glass; on the white theme it would vanish, so there it is a soft shade.
        float strength = mLight ? 0.35f : 1f;
        mShader.setFloatUniform("origin", margin, margin);
        mShader.setFloatUniform("size", w, h);
        mShader.setFloatUniform("amount", amount);
        mShader.setFloatUniform("dispersion", bar ? 0.12f : 0.3f);
        mShader.setFloatUniform("light", (bar ? 0.46f : 0.26f) * strength, (bar ? 0.33f : 0.2f) * strength,
                20f * mDp, (bar ? 0.3f : 0.2f) * (mLight ? 0.6f : 1f));
        mShader.setFloatUniform("dp", mDp);
        mShader.setFloatUniform("ink", mLight ? 0f : 1f);
        RenderEffect lens = RenderEffect.createRuntimeShaderEffect(mShader, "content");
        return blur <= 0f ? lens : RenderEffect.createChainEffect(lens,
                RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
    }
}
