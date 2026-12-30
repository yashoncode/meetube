package com.newtube.mobile.ui.common;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

/**
 * MEETUBE(issue #733): the Liquid sheet style. A sheet as a slab of clear glass: flat in the middle,
 * where the page is only softened so the sheet's words can be read, and along its edge clear: it bends the sharp page like {@link LiquidRod} does, with a
 * thinner tint and a soft light.
 */
@RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
final class LiquidLens {
    private static final String AGSL =
            "uniform shader content;\n"
            + "uniform shader soft;\n"
            + "uniform float spread;\n" // between the soft page's samples
            + "uniform float4 box;\n" // left, top, width, height
            + "uniform float radius;\n"
            + "uniform float4 tint;\n"
            + "uniform float2 light;\n" // its strength, its colour (white, or a shade on the light theme)
            // the page at a quarter size, through a small tent: no grid of its pixels, no blur pass
            + "half3 softened(float2 at) {\n"
            + "    float2 x = float2(spread, 0.0);\n"
            + "    float2 y = float2(0.0, spread);\n"
            + "    half3 sum = soft.eval(at).rgb * 4.0;\n"
            + "    sum += (soft.eval(at - x).rgb + soft.eval(at + x).rgb + soft.eval(at - y).rgb + soft.eval(at + y).rgb) * 2.0;\n"
            + "    sum += soft.eval(at - x - y).rgb + soft.eval(at + x - y).rgb + soft.eval(at - x + y).rgb + soft.eval(at + x + y).rgb;\n"
            + "    return sum / 16.0;\n"
            + "}\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = box.zw * 0.5;\n"
            + "    float2 p = coord - box.xy - halfSize;\n"
            + "    float2 corner = max(abs(p) - (halfSize - float2(radius)), 0.0);\n"
            + "    float reach = length(corner);\n"
            // the flat middle, most of the sheet
            + "    float depth = radius * 0.7;\n" // less than the corner's radius, so the flat middle is rounded too
            + "    if (reach <= radius - depth) return half4(mix(softened(coord), half3(tint.rgb), half(tint.a)), 1.0);\n"
            + "    float u = clamp(1.0 - (radius - reach) / depth, 0.0, 1.0);\n"
            // short of the full circle, whose rim squeezes the whole page into a pixel: coloured noise
            + "    float bent = u * 0.92;\n"
            + "    float2 bend = -1.4 * depth * (1.0 - sqrt(1.0 - bent * bent)) * sign(p) * corner / reach;\n"
            + "    half3 color = half3(content.eval(coord + bend * 1.04).r, content.eval(coord + bend).g,\n"
            + "            content.eval(coord + bend * 0.96).b);\n"
            + "    float clear = smoothstep(0.0, 0.8, u);\n"
            + "    if (clear < 1.0) color = mix(softened(coord + bend), color, half(clear));\n"
            + "    color = mix(color, half3(tint.rgb), half(tint.a * (1.0 - 0.5 * clear)));\n"
            + "    float down = clamp((coord.y - box.y) / box.w, 0.0, 1.0);\n"
            + "    float glow = light.x * mix(1.0, 0.7, down) * u * u * u;\n"
            + "    return half4(mix(color, half3(light.y), half(glow)), 1.0);\n"
            + "}\n";

    private final RuntimeShader mShader = new RuntimeShader(AGSL);
    private final Matrix mSoftMatrix = new Matrix();
    private BitmapShader mPage;
    private BitmapShader mSoft;
    private float mSoftX;
    private float mSoftY;

    LiquidLens(float radius, int tint, boolean light) {
        mShader.setFloatUniform("radius", radius);
        mShader.setFloatUniform("tint", Color.red(tint) / 255f, Color.green(tint) / 255f,
                Color.blue(tint) / 255f, Color.alpha(tint) / 255f);
        mShader.setFloatUniform("light", light ? 0.15f : 0.42f, light ? 0f : 1f);
    }

    /** The page's copy, and the same one smaller by {@code softX}, {@code softY}; {@code scale}: page px per copy px. */
    void setPage(@NonNull BitmapShader page, @NonNull Bitmap soft, float softX, float softY, float scale) {
        mPage = page;
        mSoft = new BitmapShader(soft, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        // Inside another shader a bitmap does not take the paint's filtering: unset, its pixels show as blocks.
        mPage.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        mSoft.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        mSoftX = softX;
        mSoftY = softY;
        mShader.setFloatUniform("spread", 1.5f * softX * scale);
    }

    /** The glass at {@code box}, the page's copy lying at {@code matrix}; again after each change of either. */
    Shader over(@NonNull Matrix matrix, @NonNull RectF box) {
        mPage.setLocalMatrix(matrix);
        mSoftMatrix.set(matrix);
        mSoftMatrix.preScale(mSoftX, mSoftY);
        mSoft.setLocalMatrix(mSoftMatrix);
        mShader.setInputShader("content", mPage);
        mShader.setInputShader("soft", mSoft);
        mShader.setFloatUniform("box", box.left, box.top, box.width(), box.height());
        return mShader;
    }
}
