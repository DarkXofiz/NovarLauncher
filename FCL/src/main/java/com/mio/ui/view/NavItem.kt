package com.mio.ui.view

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/**
 * Yan menü öğesi. [isSelected] sayfa geçişini tetikler (diğer ekranlar da bunu kullanır),
 * görsel vurgu ise isActivated ile ayrı yönetilir.
 */
class NavItem @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onSelect: ((NavItem) -> Unit)? = null

    override fun setSelected(selected: Boolean) {
        val changed = isSelected != selected
        super.setSelected(selected)
        if (changed && selected) onSelect?.invoke(this)
    }
}
