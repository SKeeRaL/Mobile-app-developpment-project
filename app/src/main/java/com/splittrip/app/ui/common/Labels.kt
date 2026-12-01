package com.splittrip.app.ui.common

import androidx.annotation.StringRes
import com.splittrip.app.R
import com.splittrip.core.Category

@StringRes
fun Category.labelRes(): Int = when (this) {
    Category.FOOD -> R.string.category_food
    Category.TRANSPORT -> R.string.category_transport
    Category.LODGING -> R.string.category_lodging
    Category.ACTIVITY -> R.string.category_activity
    Category.SHOPPING -> R.string.category_shopping
    Category.OTHER -> R.string.category_other
}
