package com.mio.ui.view

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Tek çocuğunu tasarım piksellerinde ölçer ve ekrana orantılı olarak ölçekler.
 * Böylece ana menü her ekranda tasarım görseliyle aynı oranlarda görünür.
 * Bu kapsayıcının içindeki tüm boyutlar "px" ile yazılmalıdır.
 */
class DesignScaleLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    companion object {
        private const val DESIGN_WIDTH = 1500f
        private const val DESIGN_HEIGHT = 820f
    }

    private val factor: Float
        get() {
            val m = resources.displayMetrics
            return min(
                max(m.widthPixels, m.heightPixels) / DESIGN_WIDTH,
                min(m.widthPixels, m.heightPixels) / DESIGN_HEIGHT
            )
        }

    private fun childSpec(parentSpec: Int, size: Int, scale: Float): Int {
        val available = (MeasureSpec.getSize(parentSpec) / scale).toInt()
        return when {
            size >= 0 -> MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
            size == ViewGroup.LayoutParams.MATCH_PARENT ->
                MeasureSpec.makeMeasureSpec(available, MeasureSpec.EXACTLY)
            else -> MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val child: View = getChildAt(0) ?: return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val scale = factor
        val lp = child.layoutParams
        child.measure(
            childSpec(widthMeasureSpec, lp.width, scale),
            childSpec(heightMeasureSpec, lp.height, scale)
        )
        setMeasuredDimension(
            resolveSize(ceil(child.measuredWidth * scale).toInt(), widthMeasureSpec),
            resolveSize(ceil(child.measuredHeight * scale).toInt(), heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val child = getChildAt(0) ?: return
        val scale = factor
        child.pivotX = 0f
        child.pivotY = 0f
        child.scaleX = scale
        child.scaleY = scale
        child.layout(0, 0, child.measuredWidth, child.measuredHeight)
    }
}
