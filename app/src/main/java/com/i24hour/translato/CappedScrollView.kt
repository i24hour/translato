package com.i24hour.translato

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** Grows with its content up to 40% of the screen height, then scrolls. */
class CappedScrollView(context: Context, attrs: AttributeSet?) : ScrollView(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cap = (resources.displayMetrics.heightPixels * 0.4).toInt()
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
    }
}
